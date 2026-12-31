package com.noir.lynx.feature.navigation.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TuningSearchIndexTest {

    private val validCategoryIds = TuningCategory.entries.map { it.id }.toSet()
    private val maxTabByCategory = mapOf(
        "profiles" to 1,
        "cpu" to 2,
        "gpu" to 2,
        "thermal" to 1,
        "charging" to 1,
        "memory" to 2,
        "network" to 2,
        "audio" to 3,
        "system" to 3
    )
    private val validAddonIds = setOf(
        "autoskip", "glow", "combo", "zonetouch", "focus_shield",
        "awake_brightness", "net_stabilizer", "cooldown_timer",
        "game_unlocker", "magic_box", "recorder", "floating"
    )

    @Test
    fun allEntriesTargetValidCategoriesSubTabsAndAddons() {
        val ids = mutableSetOf<String>()
        TuningSearchIndex.entries.forEach { entry ->
            assertTrue("Duplicate id: ${entry.id}", ids.add(entry.id))
            assertTrue("Invalid categoryId: ${entry.categoryId}", entry.categoryId in validCategoryIds)
            assertTrue("Blank title for ${entry.id}", entry.title.isNotBlank())
            assertTrue("Blank breadcrumb for ${entry.id}", entry.breadcrumb.isNotBlank())
            entry.subTabIndex?.let { tab ->
                val max = maxTabByCategory[entry.categoryId]
                    ?: error("Unexpected subTabIndex for ${entry.categoryId}")
                assertTrue("subTabIndex out of bounds for ${entry.id}: $tab (max $max)", tab in 0..max)
            }
            if (entry.addonId != null) {
                assertEquals("addonId only valid for addons category", "addons", entry.categoryId)
                assertTrue("Unknown addonId: ${entry.addonId}", entry.addonId in validAddonIds)
            }
        }
    }

    @Test
    fun deepQueriesResolveExactSubPagesAndTabs() {
        val expected = mapOf(
            "bbr" to Triple("network", 1, null),
            "private dns" to Triple("network", 2, null),
            "kcal" to Triple("gpu", 1, null),
            "cpuidle" to Triple("cpu", 1, null),
            "joyose" to Triple("thermal", 0, null),
            "auto-cut" to Triple("charging", 0, null),
            "mglru" to Triple("memory", 1, null),
            "mmap" to Triple("audio", 0, null),
            "opsi dev" to Triple("system", 3, null),
            "unlocker" to Triple("addons", null, "game_unlocker"),
            "autoskip" to Triple("addons", null, "autoskip"),
            "haptic" to Triple("audio", 3, null)
        )

        expected.forEach { (query, target) ->
            val hits = TuningSearchIndex.search(query)
            assertFalse("Expected match for '$query'", hits.isEmpty())
            val first = hits.first()
            assertEquals("Category mismatch for '$query'", target.first, first.categoryId)
            assertEquals("Sub-tab mismatch for '$query'", target.second, first.subTabIndex)
            assertEquals("Addon mismatch for '$query'", target.third, first.addonId)
        }
    }

    @Test
    fun blankQueryReturnsEmptyAndMultiTokenMatchingWorks() {
        assertTrue(TuningSearchIndex.search("   ").isEmpty())
        val hits = TuningSearchIndex.search("bluetooth ldac")
        assertTrue(hits.any { it.categoryId == "audio" && it.subTabIndex == 1 })
        assertTrue(TuningSearchIndex.search("nonexistent_xyz_token_123").isEmpty())
    }
}
