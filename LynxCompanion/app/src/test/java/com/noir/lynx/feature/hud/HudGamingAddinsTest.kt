package com.noir.lynx.feature.hud

import com.noir.lynx.feature.hud.addins.*
import org.junit.Assert.*
import org.junit.Test

class HudGamingAddinsTest {
    @Test fun recordingSizesPreserveOrientationAndEncoderAlignment() {
        assertEquals(560 to 1280, recorderSize(1080, 2460, 0))
        assertEquals(1280 to 560, recorderSize(2460, 1080, 0))
        assertEquals(832 to 1920, recorderSize(1080, 2460, 1))
        for (quality in 0..2) {
            val size = recorderSize(1080, 2460, quality)
            assertEquals(0, size.first % 16)
            assertEquals(0, size.second % 16)
            assertTrue(size.first <= 1080 && size.second <= 2460)
        }
        assertThrows(IllegalArgumentException::class.java) { recorderSize(0, 2460, 0) }
    }
    @Test fun onlyActiveRecordingPhasesExposeStopControls() {
        for (phase in HudRecordingPhase.values()) {
            assertEquals(phase in listOf(HudRecordingPhase.COUNTDOWN, HudRecordingPhase.RECORDING, HudRecordingPhase.SAVING), HudRecordingState(phase).busy)
        }
    }
    @Test fun qosRulesAreScopedToOneUidAndUniqueOwner() {
        val token = "ab".repeat(16)
        val add = gameQosRule("iptables", "-A", 10649, token)
        assertTrue(add.contains("--uid-owner 10649"))
        assertTrue(add.contains("--comment lynx-hud-$token"))
        assertEquals(add.replace(" -A ", " -D "), gameQosRule("iptables", "-D", 10649, token))
        listOf("iptables;reboot", "nft").forEach {
            assertThrows(IllegalArgumentException::class.java) { gameQosRule(it, "-A", 10649, token) }
        }
        assertThrows(IllegalArgumentException::class.java) { gameQosRule("iptables", "-F", 10649, token) }
        assertThrows(IllegalArgumentException::class.java) { gameQosRule("iptables", "-A", 0, token) }
        assertThrows(IllegalArgumentException::class.java) { gameQosRule("iptables", "-A", 10649, "';reboot") }
    }
    @Test fun combinedGlowOpacityNeverBlocksUnderlyingTouches() {
        for (limit in listOf(0f, .2f, .8f, 1f)) {
            val alpha = glowWindowAlpha(limit)
            val combined = 1.0 - Math.pow(1.0 - alpha, 4.0)
            assertTrue(combined <= limit + .00001)
        }
    }
    @Test fun glowRejectsReplayDuplicatesOngoingAndStaleNotifications() {
        assertTrue(eligibleGlow("lynx", "chat", null, 1000, 1100, 0))
        assertTrue(eligibleGlow("lynx", "chat", 900, 1000, 1100, 0))
        assertFalse(eligibleGlow("lynx", "lynx", null, 1000, 1100, 0))
        assertFalse(eligibleGlow("lynx", "chat", 1000, 1000, 1100, 0))
        assertFalse(eligibleGlow("lynx", "chat", null, 1000, 12000, 0))
        assertFalse(eligibleGlow("lynx", "chat", null, 1000, 900, 0))
        assertFalse(eligibleGlow("lynx", "chat", null, 1000, 1100, 2))
        assertFalse(eligibleGlow("lynx", "chat", null, 1000, 1100, 512))
    }
    @Test fun restoreOnlyOurLastWriteAndPreserveUserChanges() {
        assertTrue(shouldRestore("2", "2"))
        assertFalse(shouldRestore("0", "2"))
        assertFalse(shouldRestore(null, "2"))
        assertFalse(shouldRestore("2", null))
        assertEquals("alarms", zenArgument(3))
        assertEquals("none", zenArgument(2))
    }

    @Test fun macroRequiresExactAppScreenAndGeometry() {
        fun allowed(actual: String = "com.noir.lynx", open: Boolean = false, on: Boolean = true, w: Int = 1080, h: Int = 2460) =
            canRunMagic("com.noir.lynx", actual, open, on, 1080, 2460, w, h)
        assertTrue(allowed())
        assertFalse(allowed(actual = "com.android.settings"))
        assertFalse(allowed(actual = ""))
        assertFalse(allowed(open = true))
        assertFalse(allowed(on = false))
        assertFalse(allowed(w = 2460, h = 1080))
        assertFalse(allowed(w = 0))
    }

    @Test fun macroRejectsShellMetacharactersAndOffScreenPoints() {
        listOf("", "android", "pkg;reboot", "com.app'", "com.app\ninput tap 0 0", "com.app/Activity").forEach {
            assertFalse(it, validMagicPackage(it))
        }
        assertTrue(validMagicPackage("com.example.game_2"))
        assertTrue(HudTapPoint(1, 99).valid())
        assertFalse(HudTapPoint(0, 50).valid())
        assertFalse(HudTapPoint(50, 100).valid())
    }

    @Test fun actionStateCarriesDetailMessageAndActionType() {
        val state = HudActionState(busy = false, message = 123, detailMessage = "⚡ 380 MB RAM dibebaskan", actionType = "ram")
        assertFalse(state.busy)
        assertEquals(123, state.message)
        assertEquals("⚡ 380 MB RAM dibebaskan", state.detailMessage)
        assertEquals("ram", state.actionType)
    }

    @Test fun meminfoCalculationComputesPositiveFreedMemory() {
        val beforeAvailable = 1000000L
        val afterAvailable = 1450000L
        val freedKb = (afterAvailable - beforeAvailable).coerceAtLeast(0L)
        val freedMb = (freedKb / 1024L).toInt()
        assertEquals(439, freedMb)
    }

    @Test fun glowColorResolverSupportsAllPresetsCustomHexAndFallback() {
        assertEquals(0xFF00E6BA.toInt(), resolveGlowArgb(0, ""))
        assertEquals(0xFF409CFF.toInt(), resolveGlowArgb(1, ""))
        assertEquals(0xFFFFB45C.toInt(), resolveGlowArgb(2, ""))
        assertEquals(0xFF34D399.toInt(), resolveGlowArgb(3, ""))
        assertEquals(0xFFA78BFA.toInt(), resolveGlowArgb(4, ""))
        assertEquals(0xFFFB7185.toInt(), resolveGlowArgb(5, ""))
        assertEquals(0xFF12AB34.toInt(), resolveGlowArgb(0, "#12ab34"))
        assertEquals(0xFFFF0055.toInt(), resolveGlowArgb(2, "ff0055"))
        // Invalid custom hex falls back cleanly to selected preset
        assertEquals(0xFF409CFF.toInt(), resolveGlowArgb(1, "not-a-hex"))
        assertEquals(0xFF00E6BA.toInt(), resolveGlowArgb(99, "#123"))
        assertEquals(0xFF00E6BA.toInt(), resolveGlowArgb(-1, ""))
    }

    @Test fun glowOverlayOpacityRespectsTouchOcclusionAcrossWindowCounts() {
        for (count in listOf(1, 2, 4)) {
            for (limit in listOf(0f, 0.2f, 0.8f, 1f)) {
                for (intensity in 0..2) {
                    val alpha = glowOverlayOpacity(limit, intensity, count)
                    val combined = 1.0 - Math.pow(1.0 - alpha, count.toDouble())
                    assertTrue(
                        "count=$count limit=$limit intensity=$intensity alpha=$alpha combined=$combined",
                        combined <= limit + 0.0001
                    )
                }
            }
        }
    }

    @Test fun glowFilterAndCooldownBlockSpamAndUnselectedApps() {
        val allowed = setOf("com.whatsapp", "org.telegram.messenger")
        assertTrue(shouldTriggerGlowForSource("com.instagram.android", "all", allowed, 0L, 5000L, 3))
        assertTrue(shouldTriggerGlowForSource("com.whatsapp", "selected", allowed, 0L, 5000L, 3))
        assertFalse(shouldTriggerGlowForSource("com.instagram.android", "selected", allowed, 0L, 5000L, 3))
        assertFalse(shouldTriggerGlowForSource("", "selected", allowed, 0L, 5000L, 3))
        // Cooldown window blocks rapid repeats and allows after elapsed
        assertFalse(shouldTriggerGlowForSource("com.whatsapp", "all", allowed, 5000L, 7999L, 3))
        assertTrue(shouldTriggerGlowForSource("com.whatsapp", "all", allowed, 5000L, 8000L, 3))
        assertTrue(shouldTriggerGlowForSource("com.whatsapp", "all", allowed, 5000L, 5100L, 0))
    }

    @Test fun glowDurationMapsPresetsCorrectly() {
        assertEquals(800L, glowDurationMs(0))
        assertEquals(1500L, glowDurationMs(1))
        assertEquals(2500L, glowDurationMs(2))
        assertEquals(1500L, glowDurationMs(9))
    }

    @Test fun glowPatternAlphaFollowsPulseAndDoubleEnvelopes() {
        assertEquals(0f, glowPatternAlpha("pulse", 0f), 0.001f)
        assertEquals(1f, glowPatternAlpha("pulse", 0.40f), 0.001f)
        assertEquals(0f, glowPatternAlpha("pulse", 1f), 0.001f)
        assertEquals(0f, glowPatternAlpha("double", 0f), 0.001f)
        assertEquals(1f, glowPatternAlpha("double", 0.16f), 0.001f)
        assertEquals(0.08f, glowPatternAlpha("double", 0.34f), 0.001f)
        assertEquals(1f, glowPatternAlpha("double", 0.52f), 0.001f)
        assertEquals(0f, glowPatternAlpha("double", 1f), 0.001f)
        // Out-of-range progress clamps safely
        assertEquals(0f, glowPatternAlpha("pulse", -0.5f), 0.001f)
        assertEquals(0f, glowPatternAlpha("pulse", 1.5f), 0.001f)
    }

    @Test fun glowContextGateAllowsGamingWithoutFocusModeAndBlocksNonGames() {
        // gameOnly = true: active game triggers even when Focus Mode is OFF
        assertTrue(shouldAllowGlowForContext(gameOnly = true, inGame = true, focused = false))
        // gameOnly = true: Focus Mode also allows glow
        assertTrue(shouldAllowGlowForContext(gameOnly = true, inGame = false, focused = true))
        // gameOnly = true: home screen / browsing stays silent when Focus Mode is OFF
        assertFalse(shouldAllowGlowForContext(gameOnly = true, inGame = false, focused = false))
        // gameOnly = false: always triggers regardless of game/focus state
        assertTrue(shouldAllowGlowForContext(gameOnly = false, inGame = false, focused = false))
    }

    @Test fun glowHexValidatorRejectsMalformedInputs() {
        assertTrue(isValidGlowHex("#00E6BA"))
        assertTrue(isValidGlowHex("ff0055"))
        assertTrue(isValidGlowHex("  #12ab34  "))
        assertFalse(isValidGlowHex(""))
        assertFalse(isValidGlowHex("#123"))
        assertFalse(isValidGlowHex("#1234567"))
        assertFalse(isValidGlowHex("#GGGGGG"))
    }

    @Test fun qosTargetCheckRequiresExactProcTableEntry() {
        val x698Tables = listOf("REJECT", "CLASSIFY", "NFQUEUE", "MARK", "ERROR")
        assertFalse(hasIptablesTarget(x698Tables, "DSCP"))
        assertFalse(hasIptablesTarget(listOf("DSCP_ALT", "Extension DSCP revision 0 not supported"), "DSCP"))
        assertTrue(hasIptablesTarget(listOf("MARK", "  DSCP  ", "CLASSIFY"), "DSCP"))
    }

    @Test fun networkPresetNormalizationMatchesLynxdBranches() {
        assertEquals("oem", com.noir.lynx.feature.hud.network.normalizeNetworkPreset("oem"))
        assertEquals("oem", com.noir.lynx.feature.hud.network.normalizeNetworkPreset("DEFAULT"))
        assertEquals("balance", com.noir.lynx.feature.hud.network.normalizeNetworkPreset("balance"))
        assertEquals("balance", com.noir.lynx.feature.hud.network.normalizeNetworkPreset("balanced"))
        assertEquals("gaming", com.noir.lynx.feature.hud.network.normalizeNetworkPreset("gaming"))
        assertEquals("gaming", com.noir.lynx.feature.hud.network.normalizeNetworkPreset("esports"))
        assertEquals("throughput", com.noir.lynx.feature.hud.network.normalizeNetworkPreset("throughput"))
        assertNull(com.noir.lynx.feature.hud.network.normalizeNetworkPreset("powersave"))
        assertNull(com.noir.lynx.feature.hud.network.normalizeNetworkPreset(""))
    }

    @Test fun recorderHelpersReturnConsistentBitrateAndDuration() {
        assertEquals(4_000_000, recorderBitrateBps(0))
        assertEquals(8_000_000, recorderBitrateBps(1))
        assertEquals(16_000_000, recorderBitrateBps(2))
        assertEquals(24_000_000, recorderBitrateBps(3))
        assertEquals(8_000_000, recorderBitrateBps(99))
        assertEquals(0, recorderDurationSeconds(unlimited = true))
        assertEquals(180, recorderDurationSeconds(unlimited = false))
    }

    @Test fun wifiLockReasonTrackerSharesOnePhysicalLock() {
        val tracker = com.noir.lynx.feature.hud.network.WifiLockReasonTracker()
        assertFalse(tracker.shouldHold())
        // Turbo acquires shared lock
        assertTrue(tracker.setReason(com.noir.lynx.feature.hud.network.WIFI_LOCK_REASON_TURBO, true))
        // Manual sidebar toggle joins same lock
        assertTrue(tracker.setReason(com.noir.lynx.feature.hud.network.WIFI_LOCK_REASON_MANUAL, true))
        // Turning manual OFF must keep lock held while Turbo is active
        assertTrue(tracker.setReason(com.noir.lynx.feature.hud.network.WIFI_LOCK_REASON_MANUAL, false))
        assertEquals(setOf(com.noir.lynx.feature.hud.network.WIFI_LOCK_REASON_TURBO), tracker.snapshot())
        // Turning Turbo OFF releases physical lock
        assertFalse(tracker.setReason(com.noir.lynx.feature.hud.network.WIFI_LOCK_REASON_TURBO, false))
        assertFalse(tracker.shouldHold())
        // clear() drops all reasons on screen-off / teardown
        tracker.setReason(com.noir.lynx.feature.hud.network.WIFI_LOCK_REASON_TURBO, true)
        tracker.setReason(com.noir.lynx.feature.hud.network.WIFI_LOCK_REASON_MANUAL, true)
        assertFalse(tracker.clear())
        assertTrue(tracker.snapshot().isEmpty())
    }

    @Test fun networkBaselineSnapshotPreservesCustomTuningAndBuildsSafeRestore() {
        val custom = com.noir.lynx.feature.hud.network.HudNetworkBaselineSnapshot(
            preset = "custom",
            tcpAlgo = "westwood",
            qdisc = "cake",
            lowLatency = false,
            scanGuard = true,
            rps = true,
            tcpBuffers = false,
            tcpFastopen = false,
            hwRadio = false,
            ipv6Disable = true,
            mobileStandby = false,
            tetherOffload = true
        )
        val roundTripped = com.noir.lynx.feature.hud.network.HudNetworkBaselineSnapshot.fromJson(custom.toJson().toString())
        assertEquals(custom, roundTripped)

        val restoreCmds = com.noir.lynx.feature.hud.network.buildNetworkRestoreCommands(
            bin = "/data/adb/modules/Lynx/system/bin/lynxd",
            snapshot = custom,
            reengageLiteTurbo = false
        )
        val joined = restoreCmds.joinToString("\n")
        assertFalse("custom restore must NOT collapse to balance preset", joined.contains("network preset balance"))
        assertTrue(joined.contains("network feature low_latency off"))
        assertTrue(joined.contains("network feature scan_guard on"))
        assertTrue(joined.contains("network feature rps_only on"))
        assertTrue(joined.contains("network feature ipv6_disable on"))
        assertTrue(joined.contains("network feature mobile_standby off"))
        assertTrue(joined.contains("echo 'westwood' > /proc/sys/net/ipv4/tcp_congestion_control"))
        assertTrue(joined.contains("network set-qdisc 'cake'"))

        val liteCmds = com.noir.lynx.feature.hud.network.buildNetworkRestoreCommands(
            bin = "/data/adb/modules/Lynx/system/bin/lynxd",
            snapshot = custom,
            reengageLiteTurbo = true,
            liteCellularStandby = false
        ).joinToString("\n")
        assertTrue(liteCmds.contains("network feature low_latency on"))
        assertTrue(liteCmds.contains("network feature mobile_standby off"))
        assertTrue(liteCmds.contains("echo 'westwood' > /proc/sys/net/ipv4/tcp_congestion_control"))
    }
}
