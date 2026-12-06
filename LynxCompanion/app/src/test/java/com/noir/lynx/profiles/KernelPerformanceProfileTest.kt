package com.noir.lynx.profiles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class KernelPerformanceProfileTest {
    @Test
    fun acceptsPortableProfileWithKnownBaseAndDomainPolicies() {
        val profile = KernelPerformanceProfile(
            id = "daily_multitask",
            name = "Daily Multitask",
            baseProfile = "balance",
            domainProfiles = mapOf(ProfileDomain.CPU to "performance", ProfileDomain.GPU to "balanced"),
            settings = mapOf("memory.swappiness" to "60")
        )
        assertNull(profile.validate())
    }

    @Test
    fun rejectsInvalidIdsUnknownSettingsAndUnsafeThermalBypass() {
        val invalidId = KernelPerformanceProfile("../bad", "Bad", baseProfile = "balance")
        assertNotNull(invalidId.validate())

        val arbitrary = KernelPerformanceProfile("valid", "Valid", baseProfile = "balance", settings = mapOf("shell.command" to "anything"))
        assertNotNull(arbitrary.validate())

        val unsafe = KernelPerformanceProfile("unsafe", "Unsafe", baseProfile = "extreme", settings = mapOf("thermal.full_bypass" to "true"))
        assertNotNull(unsafe.validate())
    }

    @Test
    fun appliesSafetyLimitsToExplicitBatteryAndThermalFields() {
        val outOfRangeBattery = KernelPerformanceProfile(
            "battery_limit", "Battery Limit", baseProfile = "balance",
            settings = mapOf("charging.max_battery_percent" to "110"),
            includedSensitiveSettings = setOf("charging.max_battery_percent")
        )
        assertNotNull(outOfRangeBattery.validate())

        val safe = outOfRangeBattery.copy(settings = mapOf("charging.max_battery_percent" to "85"))
        assertNull(safe.validate())
    }

    @Test
    fun catalogKeepsBuiltinsAndUsesStableCustomIds() {
        val defaults = KernelProfileCatalog()
        val custom = KernelPerformanceProfile("travel", "Travel", baseProfile = "powersave")
        val catalog = defaults.copy(profiles = defaults.profiles + custom, activeId = custom.id)
        assertEquals(custom.id, catalog.find("travel")?.id)
        assertEquals("balance", KernelProfileCatalog().activeId)
    }

    @Test
    fun catalogRoundTripsCustomSettingsAndActiveId() {
        val custom = KernelPerformanceProfile(
            "quiet_day", "Quiet Day", baseProfile = "powersave",
            domainProfiles = mapOf(ProfileDomain.CPU to "powersave", ProfileDomain.GPU to "battery"),
            includedDomains = setOf(ProfileDomain.MEMORY, ProfileDomain.AUDIO),
            settings = mapOf("memory.swappiness" to "65"),
        )
        val encoded = KernelProfileCatalog(profiles = KernelProfileCatalog().profiles + custom, activeId = custom.id).toJson()
        val decoded = KernelProfileCatalog.parse(encoded)
        assertEquals("quiet_day", decoded.activeId)
        assertEquals("65", decoded.find("quiet_day")?.settings?.get("memory.swappiness"))
        assertEquals("battery", decoded.find("quiet_day")?.domainProfiles?.get(ProfileDomain.GPU))
        assertEquals(setOf(ProfileDomain.MEMORY, ProfileDomain.AUDIO), decoded.find("quiet_day")?.includedDomains)
    }

    @Test
    fun catalogReplacementLayerOverridesBuiltInAndFutureSchemaFallsBackSafely() {
        val defaults = KernelProfileCatalog()
        val replacement = defaults.find("balance")!!.copy(name = "My Balance", baseProfile = "performance")
        val catalog = defaults.copy(profiles = defaults.profiles.filterNot { it.id == "balance" } + replacement)
        assertEquals("My Balance", KernelProfileCatalog.parse(catalog.toJson()).find("balance")?.name)
        assertEquals("balance", KernelProfileCatalog.parse("{\"schema_version\":99}").activeId)
        assertTrue(KernelProfileCatalog.parse("{}").find("balance") != null)
    }

    @Test
    fun builtInsAreNotMarkedModifiedAndOnlyRealEditsTriggerModifiedFlag() {
        val builtIns = KernelPerformanceProfile.builtIns()
        assertEquals("Ekstrem", builtIns.first { it.id == "extreme" }.name)
        builtIns.forEach { profile ->
            assertFalse("Built-in ${profile.id} must not report modified initially", profile.isModifiedFromBuiltIn())
        }

        // Round-trip through JSON must remain unmodified
        val roundTripped = KernelProfileCatalog.parse(KernelProfileCatalog(profiles = builtIns).toJson())
        roundTripped.profiles.forEach { profile ->
            assertFalse("Round-tripped ${profile.id} must not report modified", profile.isModifiedFromBuiltIn())
        }

        // Modifying a domain preset or setting must accurately mark as modified
        val editedBalance = builtIns.first { it.id == "balance" }.copy(
            settings = builtIns.first { it.id == "balance" }.settings + ("thermal.custom_temp_limit_c" to "60")
        )
        assertTrue(editedBalance.isModifiedFromBuiltIn())

        // Non-built-in custom profile never uses built-in modified badge
        val custom = KernelPerformanceProfile("custom_fast", "Fast", baseProfile = "performance", builtIn = false)
        assertFalse(custom.isModifiedFromBuiltIn())
    }

    @Test
    fun legacyPreRc508ExtremeDefaultMigratesCleanlyWithoutModifiedBadge() {
        val legacyJson = """
            {
              "schema_version": 1,
              "active_id": "balance",
              "profiles": [
                {
                  "id": "extreme",
                  "name": "Extreme",
                  "description": "Profil bawaan Lynx",
                  "base_profile": "extreme",
                  "built_in": true,
                  "domain_profiles": {"cpu": "extreme", "gpu": "extreme", "display": "120", "thermal": "dominant"},
                  "included_domains": [],
                  "settings": {"thermal.mode": "dominant", "thermal.custom_temp_limit_c": "75", "display_touch.refresh_rate_lock": "120"},
                  "included_sensitive_settings": ["thermal.custom_temp_limit_c", "thermal.mode"]
                }
              ]
            }
        """.trimIndent()
        val (migratedCatalog, migrated) = KernelProfileCatalog.parseWithMigration(legacyJson)
        assertTrue(migrated)
        val extreme = migratedCatalog.find("extreme")!!
        assertEquals("Ekstrem", extreme.name)
        assertEquals("extreme", extreme.domainProfiles[ProfileDomain.THERMAL])
        assertEquals("extreme", extreme.settings["thermal.mode"])
        assertFalse("Migrated legacy Extreme default must not appear modified", extreme.isModifiedFromBuiltIn())

        // Genuine user edits on top of extreme must be preserved and remain marked modified
        val customizedLegacyJson = legacyJson.replace(
            "\"display_touch.refresh_rate_lock\": \"120\"",
            "\"display_touch.refresh_rate_lock\": \"90\", \"memory.swappiness\": \"80\""
        )
        val (preservedCatalog, preservedMigrated) = KernelProfileCatalog.parseWithMigration(customizedLegacyJson)
        assertFalse(preservedMigrated)
        val editedExtreme = preservedCatalog.find("extreme")!!
        assertEquals("80", editedExtreme.settings["memory.swappiness"])
        assertTrue(editedExtreme.isModifiedFromBuiltIn())
    }
}
