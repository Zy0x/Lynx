package com.noir.lynx.feature.hud

import com.noir.lynx.feature.hud.data.HudDockPolicy
import org.junit.Assert.*
import org.junit.Test

class HudDockPolicyTest {
    @Test fun migrationKeepsAvailableLegacyFavoritesButExplicitEmptyStaysEmpty() {
        val installed = setOf("com.android.chrome", "com.whatsapp", "custom.launcher")
        assertEquals(listOf("com.android.chrome", "com.whatsapp"), HudDockPolicy.packages(null, installed))
        assertTrue(HudDockPolicy.packages(emptyList(), installed).isEmpty())
    }

    @Test fun anyInstalledAppCanBeAddedAndOrderSurvivesMissingPackages() {
        val saved = listOf("custom.launcher", "absent", "com.android.chrome", "custom.launcher")
        assertEquals(listOf("custom.launcher", "com.android.chrome"),
            HudDockPolicy.packages(saved, setOf("custom.launcher", "com.android.chrome")))
        assertEquals(listOf("custom.launcher", "absent", "com.android.chrome"),
            HudDockPolicy.packages(saved, setOf("custom.launcher", "absent", "com.android.chrome")))
    }

    @Test fun moveSafelyReordersInstalledPackagesEvenWithUninstalledOrNullSavedList() {
        val installed = setOf("com.a", "com.b", "com.c")
        val saved = listOf("com.missing", "com.a", "com.gone", "com.b", "com.c")

        assertEquals(
            listOf("com.missing", "com.b", "com.gone", "com.a", "com.c"),
            HudDockPolicy.move(saved, installed, "com.a", delta = +1)
        )
        assertEquals(
            listOf("com.missing", "com.a", "com.gone", "com.c", "com.b"),
            HudDockPolicy.move(saved, installed, "com.c", delta = -1)
        )
        // Out-of-bounds or missing target must never crash and keeps order intact
        assertEquals(
            saved,
            HudDockPolicy.move(saved, installed, "com.a", delta = -1)
        )
        assertEquals(
            saved,
            HudDockPolicy.move(saved, installed, "com.nonexistent", delta = -1)
        )
        assertEquals(
            listOf("com.whatsapp", "com.android.chrome"),
            HudDockPolicy.move(null, setOf("com.android.chrome", "com.whatsapp"), "com.whatsapp", delta = -1)
        )
    }

    @Test fun toggleAddsAndRemovesCleanlyWithoutDuplicates() {
        val installed = setOf("com.android.chrome", "com.whatsapp", "com.custom")
        val added = HudDockPolicy.toggle(null, installed, "com.custom", enable = true)
        assertEquals(listOf("com.android.chrome", "com.whatsapp", "com.custom"), added)
        val removed = HudDockPolicy.toggle(added, installed, "com.android.chrome", enable = false)
        assertEquals(listOf("com.whatsapp", "com.custom"), removed)
    }
}
