package com.noir.lynx.feature.hud.autoskip

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.CoroutineContext
import kotlin.math.max
import kotlin.math.min

/**
 * Pure power/anti-conflict cadence policy for Auto-Pickup and Auto-Skip.
 */
internal object AutoPickupPowerPolicy {
    fun shouldKeepLoopAliveInPaused(
        isEnabled: Boolean,
        autoPickupEnabled: Boolean,
        pauseWithOverlay: Boolean
    ): Boolean = isEnabled && autoPickupEnabled && !pauseWithOverlay

    fun shouldSkipPickupScan(
        autoPickupEnabled: Boolean,
        touchYieldEnabled: Boolean,
        isTouchingOrRecent: Boolean
    ): Boolean = autoPickupEnabled && touchYieldEnabled && isTouchingOrRecent

    fun computeStandbyDelayMs(
        mode: GenshinSkipRunner.SkipMode,
        autoPickupEnabled: Boolean,
        touchYieldEnabled: Boolean,
        isTouchingOrRecent: Boolean,
        consecutiveInactiveCount: Int
    ): Long {
        if (mode == GenshinSkipRunner.SkipMode.PAUSED) {
            return if (touchYieldEnabled && isTouchingOrRecent) {
                1800L
            } else {
                when {
                    consecutiveInactiveCount <= 2 -> 700L
                    consecutiveInactiveCount <= 6 -> 1300L
                    consecutiveInactiveCount <= 12 -> 2200L
                    else -> 3000L
                }
            }
        }
        return if (touchYieldEnabled && isTouchingOrRecent) {
            if (consecutiveInactiveCount <= 3) 1400L else 2000L
        } else if (autoPickupEnabled) {
            when {
                consecutiveInactiveCount <= 2 -> 650L
                consecutiveInactiveCount <= 6 -> 1200L
                consecutiveInactiveCount <= 12 -> 2000L
                else -> 2600L
            }
        } else {
            when {
                consecutiveInactiveCount <= 2 -> 260L
                consecutiveInactiveCount <= 6 -> 500L
                consecutiveInactiveCount <= 12 -> 850L
                else -> 1200L
            }
        }
    }

    fun computePostPickupCooldownMs(collectAllTapped: Boolean): Long =
        if (collectAllTapped) 480L else 220L

    fun needsDialogueTransitionConfirmation(
        previousScene: GenshinSkipEngine.SceneType,
        detectedScene: GenshinSkipEngine.SceneType,
        confidence: Float
    ): Boolean = !previousScene.isSkippableDialogue &&
        detectedScene.isSkippableDialogue &&
        confidence < 0.99f
}

/**
 * Ultra-low overhead, lag-free Dialogue Auto-Skip & Auto-Pickup Runner.
 * Supports 3 discrete operational modes:
 * - [SkipMode.PAUSED]: Zero taps, 100% player control for combat & navigation.
 * - [SkipMode.AUTO]: Scene-Aware Auto-Skip using 2D structural dialogue disc-pair recognition.
 * - [SkipMode.MANUAL]: Continuous Fast-Burst Nonstop tapping without vision/pixel checks.
 *
 * Uses a single synchronous dedicated root pipe so synthetic taps never backlog in the shared
 * libsu queue and immediately pause whenever any overlay surface is touched or opened.
 *
 * Cycles via floating trigger pill in 4 stages:
 * PAUSED -> AUTO -> PAUSED -> MANUAL -> PAUSED -> AUTO ...
 */
class GenshinSkipRunner(
    private val context: Context,
    private val scope: CoroutineScope
) {
    enum class SkipMode {
        PAUSED,
        AUTO,
        MANUAL
    }

    companion object {
        private const val MIN_INTER_TAP_GAP_MS = 45L
        private const val EST_TAP_EXEC_MS = 95L
        private const val TOUCH_CLICK_COOLDOWN_MS = 120L
        private const val TOUCH_RELEASE_COOLDOWN_MS = 320L
        private const val OVERLAY_TOUCH_FAILSAFE_MS = 4500L
        private const val PICKUP_TOUCH_QUIET_MS = 220L
        private const val PICKUP_PRE_TAP_QUIET_MS = 160L
    }

    private val modeState = MutableStateFlow(SkipMode.PAUSED)
    val currentMode = modeState.asStateFlow()

    private val activeState = MutableStateFlow(false)
    val isSkipping = activeState.asStateFlow()

    private val pausedState = MutableStateFlow(true)
    val isPaused = pausedState.asStateFlow()

    private val executingState = MutableStateFlow(false)
    val isTappingLive = executingState.asStateFlow()

    private val pickingUpState = MutableStateFlow(false)
    val isPickingUpLive = pickingUpState.asStateFlow()

    @Volatile
    var currentForegroundPackage: String = ""

    @Volatile
    var isHudOpen: Boolean = false

    @Volatile
    var speedMs: Long = 350L

    @Volatile
    var targetChoiceBottom: Boolean = false

    @Volatile
    var choiceRank: Int = 1

    @Volatile
    var autoPickupEnabled: Boolean = false

    @Volatile
    var autoPickupCollectAll: Boolean = true

    @Volatile
    var autoPickupTouchYield: Boolean = true

    @Volatile
    var autoPickupPauseWithOverlay: Boolean = true

    @Volatile
    var manualUseTwoPins: Boolean = true

    @Volatile
    var manualPin1X: Float = 0.90f

    @Volatile
    var manualPin1Y: Float = 0.13f

    @Volatile
    var manualPin2X: Float = 0.50f

    @Volatile
    var manualPin2Y: Float = 0.78f

    @Volatile
    var manualTouchYield: Boolean = true

    @Volatile
    var betaProfile: AutoSkipBetaProfileData = AutoSkipBetaProfileData()

    @Volatile
    var visionPack: InstalledVisionPack? = null

    @Volatile
    var packPackages: Set<String> = emptySet()

    private fun isGenshinVisionActive(): Boolean =
        GameSkipProfileRegistry.isGenshinVision(currentForegroundPackage)

    private fun hasActiveVisionPack(): Boolean =
        !isGenshinVisionActive() && visionPack != null

    @Volatile
    var screenWidth: Int = 2460

    @Volatile
    var screenHeight: Int = 1080

    @Volatile
    var isEnabled: Boolean = false

    @Volatile
    var skipNarrationScreens: Boolean = true

    @Volatile
    var hapticEnabled: Boolean = true

    @Volatile
    var manualTimeoutSec: Int = 60

    @Volatile
    var customPackages: Set<String> = emptySet()

    @Volatile
    private var overlayInteracting: Boolean = false

    @Volatile
    private var overlayTouchStartedMs: Long = 0L

    @Volatile
    private var touchResumeDeadlineMs: Long = 0L

    private val overlayRects = ConcurrentHashMap<String, GenshinSkipEngine.OverlayRect>()
    private val tapPipe = RootTapPipeClient(scope)
    private val frameProbe = RootFrameProbeClient(scope)
    private val touchWatcher = RootTouchWatcher(scope)

    // Reusable zero-GC vision scratch buffers (released immediately on full idle/stop)
    private val reusableHeaderBuf = ByteArray(16)
    private var reusableSkipBuf: ByteArray? = null
    private var reusableHeaderFullBuf: ByteArray? = null
    private var reusableTopBandBuf: ByteArray? = null
    private var reusableMidBandBuf: ByteArray? = null
    private var reusableBottomBandBuf: ByteArray? = null

    private fun releaseVisionBuffers() {
        reusableSkipBuf = null
        reusableHeaderFullBuf = null
        reusableTopBandBuf = null
        reusableMidBandBuf = null
        reusableBottomBandBuf = null
    }

    private var tapJob: Job? = null
    private val tapJobGeneration = AtomicLong(0L)
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private fun syncTouchWatcherState() {
        val activeLoop = tapJob?.isActive == true
        val genshin = isGenshinVisionActive()
        val needTouchWatcher = activeLoop && isEnabled && (
            (genshin && modeState.value == SkipMode.AUTO) ||
                (genshin && autoPickupEnabled && autoPickupTouchYield &&
                    (modeState.value != SkipMode.PAUSED || !autoPickupPauseWithOverlay)) ||
                (!genshin && visionPack != null && modeState.value == SkipMode.AUTO) ||
                (!genshin && visionPack == null && betaProfile.touchYield && modeState.value == SkipMode.MANUAL)
        )
        if (needTouchWatcher) touchWatcher.start() else touchWatcher.stop()
    }

    private fun launchTapLoop() {
        val gen = tapJobGeneration.incrementAndGet()
        tapJob?.cancel()
        tapJob = scope.launch(Dispatchers.IO) { runTapLoop(gen) }
        syncTouchWatcherState()
    }

    private fun cancelTapLoop() {
        tapJobGeneration.incrementAndGet()
        pickingUpState.value = false
        executingState.value = false
        touchWatcher.stop()
        tapJob?.cancel()
        tapJob = null
        tapPipe.closeAsync()
        frameProbe.closeAsync()
        releaseVisionBuffers()
    }

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vibratorManager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun syncState(
        pkg: String,
        isHudOpen: Boolean,
        width: Int,
        height: Int,
        enabled: Boolean,
        speedMs: Long,
        targetChoiceBottom: Boolean,
        skipNarrationScreens: Boolean = true,
        hapticEnabled: Boolean = true,
        manualTimeoutSec: Int = 60,
        customPackages: Set<String> = emptySet(),
        choiceRank: Int = if (targetChoiceBottom) 0 else 1,
        autoPickupEnabled: Boolean = false,
        autoPickupCollectAll: Boolean = true,
        autoPickupTouchYield: Boolean = true,
        autoPickupPauseWithOverlay: Boolean = true,
        manualUseTwoPins: Boolean = true,
        manualPin1X: Float = 0.90f,
        manualPin1Y: Float = 0.13f,
        manualPin2X: Float = 0.50f,
        manualPin2Y: Float = 0.78f,
        manualTouchYield: Boolean = true,
        betaProfile: AutoSkipBetaProfileData = AutoSkipBetaProfileData(),
        visionPack: InstalledVisionPack? = null,
        packPackages: Set<String> = emptySet()
    ) {
        this.currentForegroundPackage = pkg
        this.isHudOpen = isHudOpen
        this.screenWidth = width
        this.screenHeight = height
        this.isEnabled = enabled
        this.speedMs = speedMs.coerceAtLeast(45L)
        this.targetChoiceBottom = (choiceRank == 0) || targetChoiceBottom
        this.choiceRank = choiceRank.coerceIn(0, 5)
        val isGenshin = GameSkipProfileRegistry.isGenshinVision(pkg)
        this.autoPickupEnabled = isGenshin && autoPickupEnabled
        this.autoPickupCollectAll = autoPickupCollectAll
        this.autoPickupTouchYield = autoPickupTouchYield
        this.autoPickupPauseWithOverlay = autoPickupPauseWithOverlay
        this.manualUseTwoPins = manualUseTwoPins
        this.manualPin1X = GameSkipProfileRegistry.clampPinX(manualPin1X)
        this.manualPin1Y = GameSkipProfileRegistry.clampPinY(manualPin1Y)
        this.manualPin2X = GameSkipProfileRegistry.clampPinX(manualPin2X)
        this.manualPin2Y = GameSkipProfileRegistry.clampPinY(manualPin2Y)
        this.manualTouchYield = manualTouchYield
        this.betaProfile = betaProfile
        this.visionPack = if (isGenshin) null else visionPack
        this.packPackages = packPackages
        this.skipNarrationScreens = skipNarrationScreens
        this.hapticEnabled = hapticEnabled
        this.manualTimeoutSec = manualTimeoutSec.coerceIn(15, 300)
        this.customPackages = customPackages

        if (isHudOpen) {
            executingState.value = false
            pickingUpState.value = false
        }
        val inSupportedGame = GenshinSkipEngine.isGameSupported(pkg, customPackages, packPackages)
        val keepPausedLoop = AutoPickupPowerPolicy.shouldKeepLoopAliveInPaused(
            isEnabled = enabled,
            autoPickupEnabled = this.autoPickupEnabled,
            pauseWithOverlay = autoPickupPauseWithOverlay
        ) && inSupportedGame
        if (!enabled || (pkg.isNotBlank() && !inSupportedGame)) {
            if (modeState.value != SkipMode.PAUSED) {
                setMode(SkipMode.PAUSED)
            }
            cancelTapLoop()
        } else if (!isGenshin && this.visionPack == null && modeState.value == SkipMode.AUTO) {
            setMode(SkipMode.MANUAL)
        } else if (keepPausedLoop && modeState.value == SkipMode.PAUSED && tapJob?.isActive != true) {
            launchTapLoop()
        } else if (!keepPausedLoop && modeState.value == SkipMode.PAUSED && tapJob?.isActive == true) {
            cancelTapLoop()
        } else {
            syncTouchWatcherState()
        }
    }

    /** Immediately notifies the runner that the sidebar / classic HUD expanded or collapsed. */
    fun setHudOpenImmediate(open: Boolean) {
        this.isHudOpen = open
        if (open) {
            executingState.value = false
            pickingUpState.value = false
        }
    }

    /** Registers or clears a live overlay window bounds rect so synthetic taps never self-tap overlays. */
    fun updateOverlayRect(key: String, rect: GenshinSkipEngine.OverlayRect?) {
        if (rect == null || rect.right <= rect.left || rect.bottom <= rect.top) {
            overlayRects.remove(key)
        } else {
            overlayRects[key] = rect
        }
    }

    /** Pauses synthetic tap dispatch immediately while a finger interacts with any Lynx overlay. */
    fun onOverlayTouchChanged(touching: Boolean, wasDrag: Boolean = false) {
        val now = SystemClock.uptimeMillis()
        if (touching) {
            overlayTouchStartedMs = now
            overlayInteracting = true
            executingState.value = false
        } else {
            overlayInteracting = false
            val cooldown = if (wasDrag) TOUCH_RELEASE_COOLDOWN_MS else TOUCH_CLICK_COOLDOWN_MS
            touchResumeDeadlineMs = now + cooldown
        }
    }

    /** Returns true while a synthetic tap is executing or recently completed, suppressing false outside-touch closes. */
    fun isSyntheticTapWindow(graceMs: Long = 650L): Boolean {
        val now = SystemClock.uptimeMillis()
        return tapPipe.tapInFlight ||
            (now - tapPipe.lastTapEndedMs) in 0L..graceMs ||
            (now - tapPipe.lastTapStartedMs) in 0L..(graceMs + 250L)
    }

    /** Returns true when an overlay ACTION_CANCEL closely coincides with an injected synthetic tap. */
    fun shouldRecoverCancelledTap(windowMs: Long = 280L): Boolean {
        if (modeState.value == SkipMode.PAUSED && (!autoPickupEnabled || autoPickupPauseWithOverlay)) return false
        val now = SystemClock.uptimeMillis()
        return tapPipe.tapInFlight ||
            (now - tapPipe.lastTapEndedMs) in 0L..windowMs ||
            (now - tapPipe.lastTapStartedMs) in 0L..windowMs
    }

    private fun isTouchShieldActive(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (overlayInteracting) {
            if (now - overlayTouchStartedMs > OVERLAY_TOUCH_FAILSAFE_MS) {
                overlayInteracting = false
            } else {
                return true
            }
        }
        return (touchResumeDeadlineMs - now) > 0L
    }

    private fun shouldSuppressAutomationBase(): Boolean {
        val isScreenOn = powerManager?.isInteractive ?: true
        return !isScreenOn ||
            isHudOpen ||
            isTouchShieldActive() ||
            !isEnabled ||
            !GenshinSkipEngine.isGameSupported(currentForegroundPackage, customPackages, packPackages)
    }

    private fun shouldSuppressTappingNow(): Boolean {
        val keepInPaused = AutoPickupPowerPolicy.shouldKeepLoopAliveInPaused(
            isEnabled = isEnabled,
            autoPickupEnabled = autoPickupEnabled,
            pauseWithOverlay = autoPickupPauseWithOverlay
        )
        val hasActiveWork = modeState.value != SkipMode.PAUSED || keepInPaused
        return shouldSuppressAutomationBase() || !hasActiveWork
    }

    private var lastActiveMode: SkipMode = SkipMode.MANUAL

    /**
     * Manual user toggle via floating trigger pill.
     * Cycles through operational modes alternating through Pause:
     * [SkipMode.AUTO] -> [SkipMode.PAUSED] -> [SkipMode.MANUAL] (NonStop) -> [SkipMode.PAUSED] -> [SkipMode.AUTO] ...
     */
    fun toggle() {
        if (!isGenshinVisionActive()) {
            if (visionPack != null) {
                when (modeState.value) {
                    SkipMode.PAUSED -> setMode(SkipMode.AUTO)
                    else -> {
                        lastActiveMode = SkipMode.AUTO
                        setMode(SkipMode.PAUSED)
                    }
                }
            } else {
                when (modeState.value) {
                    SkipMode.PAUSED -> setMode(SkipMode.MANUAL)
                    else -> {
                        lastActiveMode = SkipMode.MANUAL
                        setMode(SkipMode.PAUSED)
                    }
                }
            }
            return
        }
        when (modeState.value) {
            SkipMode.AUTO -> {
                lastActiveMode = SkipMode.AUTO
                setMode(SkipMode.PAUSED)
            }
            SkipMode.MANUAL -> {
                lastActiveMode = SkipMode.MANUAL
                setMode(SkipMode.PAUSED)
            }
            SkipMode.PAUSED -> {
                if (lastActiveMode == SkipMode.AUTO) {
                    setMode(SkipMode.MANUAL)
                } else {
                    setMode(SkipMode.AUTO)
                }
            }
        }
    }

    fun start() {
        setMode(if (isGenshinVisionActive() || hasActiveVisionPack()) SkipMode.AUTO else SkipMode.MANUAL)
    }

    fun stop() {
        setMode(SkipMode.PAUSED)
    }

    fun setMode(mode: SkipMode) {
        val effectiveMode = if (mode == SkipMode.AUTO && !isGenshinVisionActive() && !hasActiveVisionPack()) {
            SkipMode.MANUAL
        } else {
            mode
        }
        val inSupportedGame = currentForegroundPackage.isBlank() ||
            GenshinSkipEngine.isGameSupported(currentForegroundPackage, customPackages, packPackages)
        val keepPausedLoop = AutoPickupPowerPolicy.shouldKeepLoopAliveInPaused(
            isEnabled = isEnabled,
            autoPickupEnabled = isGenshinVisionActive() && autoPickupEnabled,
            pauseWithOverlay = autoPickupPauseWithOverlay
        ) && inSupportedGame
        if (modeState.value == effectiveMode && (tapJob?.isActive == true || (effectiveMode == SkipMode.PAUSED && !keepPausedLoop))) return
        modeState.value = effectiveMode
        when (effectiveMode) {
            SkipMode.PAUSED -> {
                activeState.value = false
                pausedState.value = true
                executingState.value = false
                pickingUpState.value = false
                if (!keepPausedLoop) {
                    cancelTapLoop()
                } else if (tapJob?.isActive != true) {
                    launchTapLoop()
                } else {
                    syncTouchWatcherState()
                }
                triggerHaptic(25L)
            }
            SkipMode.AUTO -> {
                activeState.value = true
                pausedState.value = false
                executingState.value = false
                if (tapJob?.isActive != true) {
                    launchTapLoop()
                } else {
                    syncTouchWatcherState()
                }
                triggerHaptic(30L)
            }
            SkipMode.MANUAL -> {
                activeState.value = true
                pausedState.value = false
                executingState.value = true
                if (tapJob?.isActive != true) {
                    launchTapLoop()
                } else {
                    syncTouchWatcherState()
                }
                triggerHaptic(45L)
            }
        }
    }

    private fun triggerHaptic(durationMs: Long) {
        if (!hapticEnabled) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(durationMs)
            }
        } catch (_: Throwable) {}
    }

    private fun readExactStreamRange(
        stream: InputStream,
        target: ByteArray,
        offset: Int,
        length: Int,
        callerCtx: CoroutineContext
    ): Int {
        var total = 0
        while (total < length) {
            if (!callerCtx.isActive) throw CancellationException()
            val r = stream.read(target, offset + total, length - total)
            if (r <= 0) break
            total += r
        }
        return total
    }

    private fun readExactStream(stream: InputStream, target: ByteArray, callerCtx: CoroutineContext): Int =
        readExactStreamRange(stream, target, 0, target.size, callerCtx)

    private fun skipExactStreamBytes(
        stream: InputStream,
        bytesToSkip: Long,
        scratch: ByteArray,
        callerCtx: CoroutineContext
    ): Boolean {
        var skipped = 0L
        while (skipped < bytesToSkip) {
            if (!callerCtx.isActive) throw CancellationException()
            val toRead = minOf(scratch.size.toLong(), bytesToSkip - skipped).toInt()
            val r = stream.read(scratch, 0, toRead)
            if (r <= 0) return false
            skipped += r
        }
        return true
    }

    suspend fun probeFrame(includeMidScan: Boolean = true): GenshinSkipEngine.FrameVisionResult = withContext(Dispatchers.IO) {
        val callerCtx = currentCoroutineContext()
        val prevPriority = runCatching {
            android.os.Process.getThreadPriority(android.os.Process.myTid())
        }.getOrNull()
        runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
        try {
            val result = frameProbe.captureFrame { stream ->
                val headerBuf = reusableHeaderBuf
                if (readExactStream(stream, headerBuf, callerCtx) < 16) {
                    return@captureFrame GenshinSkipEngine.FrameVisionResult(
                        GenshinSkipEngine.SceneClassification(GenshinSkipEngine.SceneType.UNKNOWN, 0f, 0, 0, 0f, 0f)
                    )
                }

                val parsedHeader = GenshinSkipEngine.parseScreencapHeader(headerBuf)
                val frameW = parsedHeader?.width ?: max(screenWidth, screenHeight).coerceAtLeast(1280)
                val frameH = parsedHeader?.height ?: min(screenWidth, screenHeight).coerceAtLeast(720)
                val isBgra = parsedHeader?.isBgra == true

                if (frameW < frameH) {
                    return@captureFrame GenshinSkipEngine.FrameVisionResult(
                        GenshinSkipEngine.SceneClassification(GenshinSkipEngine.SceneType.OPEN_WORLD, 0.95f, 0, 0, 0f, 0f)
                    )
                }

                // 1. Read upper header band (y = 0..100*s) once for both legacy disc geometry and V5 opacity/NPC checks
                val hdrOpacitySpec = GenshinSkipEngine.calculateHeaderOpacityBand(frameW, frameH)
                val hdrFullBuf = reusableHeaderFullBuf?.takeIf { it.size == hdrOpacitySpec.bandBytes }
                    ?: ByteArray(hdrOpacitySpec.bandBytes).also { reusableHeaderFullBuf = it }
                if (readExactStream(stream, hdrFullBuf, callerCtx) < hdrFullBuf.size) {
                    return@captureFrame GenshinSkipEngine.FrameVisionResult(
                        GenshinSkipEngine.SceneClassification(GenshinSkipEngine.SceneType.UNKNOWN, 0f, 0, 0, 0f, 0f)
                    )
                }

                val bandSpec = GenshinSkipEngine.calculateDialogueHeaderBand(frameW, frameH)
                val topBuf = reusableTopBandBuf?.takeIf { it.size == bandSpec.bandBytes }
                    ?: ByteArray(bandSpec.bandBytes).also { reusableTopBandBuf = it }
                val topSrcOffset = (bandSpec.bandStartByte - hdrOpacitySpec.bandStartByte).toInt().coerceAtLeast(0)
                val topCopyLen = min(topBuf.size, hdrFullBuf.size - topSrcOffset)
                if (topCopyLen > 0) {
                    System.arraycopy(hdrFullBuf, topSrcOffset, topBuf, 0, topCopyLen)
                }

                val bandMetrics = GenshinSkipEngine.evaluateDialogueHeaderBand(topBuf, bandSpec, isBgra = isBgra)
                val headerOpacity = GenshinSkipEngine.evaluateHeaderOpacity(hdrFullBuf, hdrOpacitySpec, isBgra = isBgra)

                if (!bandMetrics.isConfirmedDialogue && bandMetrics.whiteRatio > 0.95f) {
                    return@captureFrame GenshinSkipEngine.FrameVisionResult(
                        GenshinSkipEngine.SceneClassification(
                            GenshinSkipEngine.SceneType.WHITE_LOADING,
                            0.99f,
                            bandMetrics.peakDiscCreamMatches,
                            0,
                            bandMetrics.blackRatio,
                            bandMetrics.whiteRatio
                        )
                    )
                }

                // Determine whether mid-band pixels are needed (dialogue choice/NPC scan OR open-world pickup scan)
                val skipBuf = reusableSkipBuf ?: ByteArray(65536).also { reusableSkipBuf = it }
                val uiScaleH = min(frameH.toFloat(), frameW.toFloat() * 9f / 16f)
                val scaleSq = max(0.45f, (uiScaleH / 1080f) * (uiScaleH / 1080f))
                val headerLooksDialogue = !headerOpacity.hasOpenWorldMinimap && (
                    headerOpacity.dimmedDiscCount >= 4 ||
                        headerOpacity.isAsymmetricNpcServiceMenu ||
                        bandMetrics.discCount >= 2 ||
                        (headerOpacity.autoCreamPixels >= (700f * scaleSq).toInt() &&
                            (bandMetrics.isConfirmedDialogue || bandMetrics.discCount >= 3))
                    )

                val midSpec = GenshinSkipEngine.calculateMidSceneBand(frameW, frameH)
                val bottomSpec = GenshinSkipEngine.calculateExpandedBottomSceneBand(frameW, frameH)

                val needMidBytes = headerLooksDialogue || (includeMidScan && autoPickupEnabled)
                var midBuf: ByteArray? = null
                var streamBytePos = hdrOpacitySpec.bandEndByte
                if (needMidBytes) {
                    val skipToMid = (midSpec.bandStartByte - streamBytePos).coerceAtLeast(0L)
                    if (!skipExactStreamBytes(stream, skipToMid, skipBuf, callerCtx)) {
                        return@captureFrame GenshinSkipEngine.FrameVisionResult(
                            GenshinSkipEngine.SceneClassification(GenshinSkipEngine.SceneType.OPEN_WORLD, 0.90f, 0, 0, 0f, 0f)
                        )
                    }
                    val allocatedMid = reusableMidBandBuf?.takeIf { it.size == midSpec.bandBytes }
                        ?: ByteArray(midSpec.bandBytes).also { reusableMidBandBuf = it }
                    if (readExactStream(stream, allocatedMid, callerCtx) < allocatedMid.size) {
                        return@captureFrame GenshinSkipEngine.FrameVisionResult(
                            GenshinSkipEngine.SceneClassification(GenshinSkipEngine.SceneType.OPEN_WORLD, 0.90f, 0, 0, 0f, 0f)
                        )
                    }
                    midBuf = allocatedMid
                    streamBytePos = midSpec.bandEndByte
                }

                // 3. Expanded bottom band (68%..97.2% H): reuses overlapping rows (68%..76%) from midBuf so stream never underflows
                val bottomBuf = reusableBottomBandBuf?.takeIf { it.size == bottomSpec.bandBytes }
                    ?: ByteArray(bottomSpec.bandBytes).also { reusableBottomBandBuf = it }
                val bottomOk = GenshinSkipEngine.assembleBottomBandFromStream(
                    currentStreamBytePos = streamBytePos,
                    midBuf = midBuf,
                    midSpec = midSpec,
                    bottomSpec = bottomSpec,
                    bottomBuf = bottomBuf,
                    skipBytes = { bytes -> skipExactStreamBytes(stream, bytes, skipBuf, callerCtx) },
                    readInto = { target, offset, len -> readExactStreamRange(stream, target, offset, len, callerCtx) }
                )
                if (!bottomOk) {
                    return@captureFrame GenshinSkipEngine.FrameVisionResult(
                        GenshinSkipEngine.SceneClassification(GenshinSkipEngine.SceneType.OPEN_WORLD, 0.90f, 0, 0, 0f, 0f)
                    )
                }

                val bottomMetrics = GenshinSkipEngine.evaluateBottomSceneBand(bottomBuf, bottomSpec, isBgra = isBgra)
                val bottomAnchor = GenshinSkipEngine.evaluateBottomDialogueAnchor(bottomBuf, bottomSpec, isBgra = isBgra)
                val scannedChoices = if (midBuf != null && headerLooksDialogue) {
                    GenshinChoiceAndPickupVision.evaluateDialogueChoices(midBuf, midSpec, isBgra = isBgra)
                } else {
                    GenshinChoiceAndPickupVision.ChoiceScanResult(emptyList(), 0)
                }
                val classification = GenshinSkipEngine.classifySceneV5(
                    frameWidth = frameW,
                    frameHeight = frameH,
                    headerMetrics = bandMetrics,
                    headerOpacity = headerOpacity,
                    bottomMetrics = bottomMetrics,
                    bottomAnchor = bottomAnchor,
                    choiceScan = scannedChoices
                )

                val choices = if (classification.sceneType == GenshinSkipEngine.SceneType.STANDARD_DIALOGUE) {
                    scannedChoices
                } else {
                    GenshinChoiceAndPickupVision.ChoiceScanResult(emptyList(), 0)
                }

                val pickups = if (includeMidScan &&
                    classification.sceneType == GenshinSkipEngine.SceneType.OPEN_WORLD &&
                    (bottomMetrics.hasOpenWorldHpBar || headerOpacity.hasOpenWorldMinimap) &&
                    autoPickupEnabled &&
                    midBuf != null
                ) {
                    GenshinChoiceAndPickupVision.evaluateOpenWorldPickups(midBuf, midSpec, isBgra = isBgra)
                } else {
                    GenshinChoiceAndPickupVision.PickupScanResult(emptyList(), 0)
                }

                GenshinSkipEngine.FrameVisionResult(classification, choices, pickups)
            }
            return@withContext result ?: GenshinSkipEngine.FrameVisionResult(
                GenshinSkipEngine.SceneClassification(GenshinSkipEngine.SceneType.UNKNOWN, 0f, 0, 0, 0f, 0f)
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            return@withContext GenshinSkipEngine.FrameVisionResult(
                GenshinSkipEngine.SceneClassification(GenshinSkipEngine.SceneType.UNKNOWN, 0f, 0, 0, 0f, 0f)
            )
        } finally {
            if (prevPriority != null) {
                runCatching { android.os.Process.setThreadPriority(prevPriority) }
            }
        }
    }

    suspend fun probeScene(): GenshinSkipEngine.SceneClassification {
        return probeFrame(includeMidScan = true).classification
    }

    suspend fun probeMatchingPixels(): Int {
        return probeScene().dialogueMatches
    }

    suspend fun isGenshinDialogueActive(): Boolean {
        return probeScene().sceneType.isSkippableDialogue
    }

    /**
     * Waits up to [durationMs] while aborting promptly on overlay touch/HUD open, and optionally
     * waking right after a physical finger lift + quiet settle so Auto-Pickup never fights the joystick.
     */
    private suspend fun awaitStandbyWait(
        durationMs: Long,
        wakeOnTouchLift: Boolean = false,
        sliceMs: Long = 100L
    ): Boolean {
        var remaining = durationMs.coerceAtLeast(0L)
        val step = sliceMs.coerceAtLeast(25L)
        val startLiftGen = touchWatcher.touchLiftGeneration.value
        while (remaining > 0L && currentCoroutineContext().isActive) {
            if (shouldSuppressTappingNow()) return false
            if (wakeOnTouchLift &&
                touchWatcher.touchLiftGeneration.value != startLiftGen &&
                touchWatcher.isQuietAfterTouch(PICKUP_TOUCH_QUIET_MS)
            ) {
                return !shouldSuppressTappingNow() && currentCoroutineContext().isActive
            }
            val slice = min(step, remaining)
            delay(slice)
            remaining -= slice
        }
        return !shouldSuppressTappingNow() && currentCoroutineContext().isActive
    }

    private suspend fun awaitWithTouchShield(durationMs: Long, sliceMs: Long = 25L): Boolean =
        awaitStandbyWait(durationMs = durationMs, wakeOnTouchLift = false, sliceMs = sliceMs)

    suspend fun probeVisionPack(installed: InstalledVisionPack): VisionEvalResult =
        withContext(Dispatchers.IO) {
            val callerCtx = currentCoroutineContext()
            val prevPriority = runCatching {
                android.os.Process.getThreadPriority(android.os.Process.myTid())
            }.getOrNull()
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
            try {
                val res = frameProbe.captureFrame { stream ->
                    val headerBuf = reusableHeaderBuf
                    if (readExactStream(stream, headerBuf, callerCtx) < 16) {
                        return@captureFrame VisionEvalResult(blockedByExcludeId = "header_unreadable")
                    }
                    val parsed = GenshinSkipEngine.parseScreencapHeader(headerBuf)
                        ?: return@captureFrame VisionEvalResult(blockedByExcludeId = "header_invalid")
                    if (parsed.width < parsed.height) {
                        return@captureFrame VisionEvalResult(blockedByExcludeId = "portrait_mode")
                    }
                    val span = VisionPackCodec.calculateCombinedBandSpan(
                        parsed.width,
                        parsed.height,
                        installed.pack.allRois(),
                        installed.pack.coordinateMode
                    )
                    val skipBuf = reusableSkipBuf ?: ByteArray(65536).also { reusableSkipBuf = it }
                    val skipBytes = (span.bandStartByte - 16L).coerceAtLeast(0L)
                    if (!skipExactStreamBytes(stream, skipBytes, skipBuf, callerCtx)) {
                        return@captureFrame VisionEvalResult(blockedByExcludeId = "stream_short")
                    }
                    val bandBuf = ByteArray(span.bandBytes)
                    if (readExactStream(stream, bandBuf, callerCtx) < bandBuf.size) {
                        return@captureFrame VisionEvalResult(blockedByExcludeId = "band_short")
                    }
                    VisionPackEvaluator.evaluateBand(
                        pack = installed.pack,
                        bandBytes = bandBuf,
                        span = span,
                        isBgra = parsed.isBgra,
                        patchSignatures = installed.patchSignatures
                    )
                }
                res ?: VisionEvalResult(blockedByExcludeId = "probe_failed")
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                VisionEvalResult(blockedByExcludeId = "probe_error")
            } finally {
                if (prevPriority != null) {
                    runCatching { android.os.Process.setThreadPriority(prevPriority) }
                }
            }
        }

    private suspend fun checkBetaStepPatchMatches(step: AutoSkipBetaStep): Boolean =
        withContext(Dispatchers.IO) {
            val expectedHex = step.signatureHex
            if (!betaProfile.matchPatch || expectedHex.isBlank()) return@withContext true
            val expectedSig = AutoSkipBetaCodec.decodeSignatureHex(expectedHex)
            if (expectedSig.size != AutoSkipBetaCodec.SIG_BYTES) return@withContext true
            val callerCtx = currentCoroutineContext()
            val prevPriority = runCatching {
                android.os.Process.getThreadPriority(android.os.Process.myTid())
            }.getOrNull()
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
            try {
                val matched = frameProbe.captureFrame { stream ->
                    val headerBuf = reusableHeaderBuf
                    if (readExactStream(stream, headerBuf, callerCtx) < 16) return@captureFrame false
                    val parsed = GenshinSkipEngine.parseScreencapHeader(headerBuf) ?: return@captureFrame false
                    val spec = AutoSkipBetaCodec.calculatePatchBandSpec(
                        parsed.width, parsed.height, step.xRatio, step.yRatio
                    )
                    val skipBuf = reusableSkipBuf ?: ByteArray(65536).also { reusableSkipBuf = it }
                    val skipBytes = (spec.bandStartByte - 16L).coerceAtLeast(0L)
                    if (!skipExactStreamBytes(stream, skipBytes, skipBuf, callerCtx)) return@captureFrame false
                    val bandBuf = ByteArray(spec.bandBytes)
                    if (readExactStream(stream, bandBuf, callerCtx) < bandBuf.size) return@captureFrame false
                    val actualSig = AutoSkipBetaCodec.samplePatchSignatureFromBand(bandBuf, spec, parsed.isBgra)
                    val simPct = AutoSkipBetaCodec.computeRgbSimilarityPct(expectedSig, actualSig)
                    simPct >= betaProfile.similarityPct
                }
                matched == true
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                false
            } finally {
                if (prevPriority != null) {
                    runCatching { android.os.Process.setThreadPriority(prevPriority) }
                }
            }
        }

    private suspend fun runTapLoop(myGeneration: Long) {
        val maxContinuousManualMs = (manualTimeoutSec.coerceIn(15, 300) * 1000L)
        val manualStartTime = System.currentTimeMillis()
        var cycleIndex = 0
        var consecutiveInactiveCount = 0
        var burstCountRemaining = 0
        var activeSceneType = GenshinSkipEngine.SceneType.UNKNOWN
        var pendingConfirmScene: GenshinSkipEngine.SceneType? = null
        var detectedChoiceTarget: GenshinSkipEngine.TapTarget? = null
        var lastVisionRuleId: String? = null
        var visionConfirmCount = 0
        val tapBin = if (Build.VERSION.SDK_INT >= 29) "cmd input tap" else "input tap"

        try {
            while ((modeState.value != SkipMode.PAUSED ||
                    AutoPickupPowerPolicy.shouldKeepLoopAliveInPaused(isEnabled, autoPickupEnabled, autoPickupPauseWithOverlay)) &&
                currentCoroutineContext().isActive
            ) {
                if (shouldSuppressTappingNow()) {
                    executingState.value = false
                    pickingUpState.value = false
                    burstCountRemaining = 0
                    pendingConfirmScene = null
                    detectedChoiceTarget = null
                    lastVisionRuleId = null
                    visionConfirmCount = 0
                    delay(if (isTouchShieldActive()) 60L else 250L)
                    continue
                }

                val genshinVision = isGenshinVisionActive()
                val activePack = if (!genshinVision) visionPack else null
                val current = if (!genshinVision && activePack == null && modeState.value == SkipMode.AUTO) {
                    SkipMode.MANUAL
                } else {
                    modeState.value
                }

                // Declarative Vision Pack v1 runner (non-Genshin add-on packs)
                if (activePack != null && current == SkipMode.AUTO) {
                    pickingUpState.value = false
                    detectedChoiceTarget = null
                    val eval = probeVisionPack(activePack)
                    val rule = eval.matchedRule
                    if (eval.blockedByExcludeId != null || rule == null) {
                        executingState.value = false
                        lastVisionRuleId = null
                        visionConfirmCount = 0
                        awaitStandbyWait(320L, wakeOnTouchLift = true, sliceMs = 60L)
                        continue
                    }
                    if (rule.guard.requireQuietTouch && touchWatcher.isPhysicalFingerDown()) {
                        executingState.value = false
                        awaitStandbyWait(360L, wakeOnTouchLift = true, sliceMs = 60L)
                        continue
                    }
                    if (lastVisionRuleId == rule.id) {
                        visionConfirmCount++
                    } else {
                        lastVisionRuleId = rule.id
                        visionConfirmCount = 1
                    }
                    if (visionConfirmCount < rule.guard.confirmFrames) {
                        executingState.value = false
                        awaitWithTouchShield(110L, sliceMs = 30L)
                        continue
                    }
                    val targets = VisionPackCodec.resolveActionTargetsPx(
                        activePack.pack, rule.action, screenWidth, screenHeight
                    )
                    if (targets.isEmpty()) {
                        executingState.value = false
                        awaitWithTouchShield(rule.guard.cooldownMs, sliceMs = 60L)
                        continue
                    }
                    val activeOverlays = overlayRects.values.toList()
                    val padPx = max(24, (min(screenWidth, screenHeight) * 28) / 1080)
                    executingState.value = true
                    repeat(rule.guard.maxBurst.coerceIn(1, 8)) {
                        for ((pt, stepDelay) in targets) {
                            if (stepDelay > 0L && !awaitWithTouchShield(stepDelay, sliceMs = 40L)) break
                            if (shouldSuppressTappingNow() || (rule.guard.requireQuietTouch && touchWatcher.isPhysicalFingerDown())) {
                                break
                            }
                            val safe = GenshinSkipEngine.resolveTapAvoidingOverlays(
                                GenshinSkipEngine.TapTarget(pt.first, pt.second),
                                activeOverlays, screenWidth, screenHeight, padPx
                            )
                            tapPipe.executeSingleTapSync(tapBin, safe.x, safe.y)
                        }
                    }
                    visionConfirmCount = 0
                    awaitWithTouchShield(rule.guard.cooldownMs.coerceIn(80L, 5000L), sliceMs = 60L)
                    continue
                }

                // Walking / Camera Gesture Shield: yield whenever physical finger holds the screen
                val yieldForCurrent = (current == SkipMode.AUTO && genshinVision) ||
                    (current == SkipMode.MANUAL && !genshinVision && betaProfile.touchYield)
                if (yieldForCurrent && touchWatcher.isPhysicalFingerDown()) {
                    executingState.value = false
                    pickingUpState.value = false
                    burstCountRemaining = 0
                    pendingConfirmScene = null
                    detectedChoiceTarget = null
                    awaitStandbyWait(360L, wakeOnTouchLift = true, sliceMs = 60L)
                    continue
                }

                if (current == SkipMode.MANUAL && (System.currentTimeMillis() - manualStartTime > maxContinuousManualMs)) {
                    setMode(SkipMode.PAUSED)
                    break
                }

                // Auto-Skip BETA (non-Genshin): replay real recorded in-game steps with optional patch matching.
                if (current == SkipMode.MANUAL && !genshinVision) {
                    pickingUpState.value = false
                    detectedChoiceTarget = null
                    val steps = betaProfile.steps
                    if (steps.isEmpty()) {
                        // Never blindly tap fake coordinates without an in-game recording.
                        executingState.value = false
                        setMode(SkipMode.PAUSED)
                        break
                    }
                    val stepIdx = cycleIndex % steps.size
                    val step = steps[stepIdx]
                    val waitBeforeMs = when {
                        cycleIndex == 0 -> 0L
                        stepIdx == 0 -> betaProfile.loopDelayMs.coerceIn(200L, 5000L)
                        else -> step.delayBeforeMs.coerceIn(0L, 10_000L)
                    }
                    if (waitBeforeMs > 0L && !awaitStandbyWait(waitBeforeMs, wakeOnTouchLift = false, sliceMs = 50L)) {
                        continue
                    }
                    if (shouldSuppressTappingNow()) {
                        executingState.value = false
                        continue
                    }
                    if (betaProfile.touchYield && touchWatcher.isPhysicalFingerDown()) {
                        executingState.value = false
                        awaitStandbyWait(360L, wakeOnTouchLift = true, sliceMs = 60L)
                        continue
                    }
                    if (betaProfile.matchPatch && step.signatureHex.isNotBlank()) {
                        val matched = checkBetaStepPatchMatches(step)
                        if (!matched) {
                            executingState.value = false
                            awaitWithTouchShield(320L, sliceMs = 60L)
                            continue
                        }
                    }
                    if (shouldSuppressTappingNow() || (betaProfile.touchYield && touchWatcher.isPhysicalFingerDown())) {
                        executingState.value = false
                        continue
                    }
                    val landW = max(screenWidth, screenHeight).coerceAtLeast(1280)
                    val landH = min(screenWidth, screenHeight).coerceAtLeast(720)
                    val rawBetaTarget = GenshinSkipEngine.TapTarget(
                        x = (landW * step.xRatio.coerceIn(0.01f, 0.99f)).toInt().coerceIn(16, landW - 16),
                        y = (landH * step.yRatio.coerceIn(0.01f, 0.99f)).toInt().coerceIn(16, landH - 16)
                    )
                    val activeOverlays = overlayRects.values.toList()
                    val padPx = max(24, (min(screenWidth, screenHeight) * 28) / 1080)
                    val safeBetaTarget = GenshinSkipEngine.resolveTapAvoidingOverlays(
                        rawBetaTarget, activeOverlays, screenWidth, screenHeight, padPx
                    )
                    executingState.value = true
                    tapPipe.executeSingleTapSync(tapBin, safeBetaTarget.x, safeBetaTarget.y)
                    cycleIndex++
                    continue
                }

                val effSpeed = speedMs.coerceAtLeast(45L)
                val estCycleMs = max(effSpeed, EST_TAP_EXEC_MS + MIN_INTER_TAP_GAP_MS)
                var directPickupTap: GenshinSkipEngine.TapTarget? = null
                var collectAllTapped = false

                if (current == SkipMode.AUTO ||
                    (current == SkipMode.PAUSED &&
                        AutoPickupPowerPolicy.shouldKeepLoopAliveInPaused(isEnabled, autoPickupEnabled, autoPickupPauseWithOverlay))
                ) {
                    if (burstCountRemaining <= 0) {
                        val isTouchingOrRecent = autoPickupTouchYield && !touchWatcher.isQuietAfterTouch(PICKUP_TOUCH_QUIET_MS)
                        val skipPickupScan = AutoPickupPowerPolicy.shouldSkipPickupScan(
                            autoPickupEnabled = autoPickupEnabled,
                            touchYieldEnabled = autoPickupTouchYield,
                            isTouchingOrRecent = isTouchingOrRecent
                        )
                        // In PAUSED pickup-only mode, if the player is actively touching/moving, yield 100% (0 screencap/GPU readback!)
                        if (current == SkipMode.PAUSED && skipPickupScan) {
                            executingState.value = false
                            pickingUpState.value = false
                            val yieldWait = AutoPickupPowerPolicy.computeStandbyDelayMs(
                                mode = current,
                                autoPickupEnabled = autoPickupEnabled,
                                touchYieldEnabled = autoPickupTouchYield,
                                isTouchingOrRecent = true,
                                consecutiveInactiveCount = consecutiveInactiveCount
                            )
                            awaitStandbyWait(yieldWait, wakeOnTouchLift = true, sliceMs = 80L)
                            continue
                        }

                        val frame = probeFrame(includeMidScan = !skipPickupScan)
                        if (shouldSuppressTappingNow()) {
                            executingState.value = false
                            pickingUpState.value = false
                            continue
                        }
                        val scene = frame.classification
                        val previousSceneType = activeSceneType
                        activeSceneType = scene.sceneType

                        if (autoPickupEnabled &&
                            !skipPickupScan &&
                            scene.sceneType == GenshinSkipEngine.SceneType.OPEN_WORLD &&
                            frame.pickups.hasLoot
                        ) {
                            directPickupTap = GenshinChoiceAndPickupVision.resolvePickupTapTarget(
                                result = frame.pickups,
                                collectAll = autoPickupCollectAll,
                                frameWidth = screenWidth,
                                frameHeight = screenHeight
                            )
                            collectAllTapped = directPickupTap != null &&
                                autoPickupCollectAll &&
                                frame.pickups.lootPills.size >= 2 &&
                                frame.pickups.nonLootCount == 0
                        }

                        if (directPickupTap != null) {
                            // Double-check physical finger didn't touch joystick during screencap capture
                            if (autoPickupTouchYield && !touchWatcher.isQuietAfterTouch(PICKUP_PRE_TAP_QUIET_MS)) {
                                directPickupTap = null
                                pickingUpState.value = false
                                executingState.value = false
                                awaitStandbyWait(350L, wakeOnTouchLift = true, sliceMs = 80L)
                                continue
                            }
                            executingState.value = false
                            pickingUpState.value = true
                            consecutiveInactiveCount = 0
                            pendingConfirmScene = null
                            detectedChoiceTarget = null
                            burstCountRemaining = 0
                        } else if (current == SkipMode.PAUSED) {
                            executingState.value = false
                            pickingUpState.value = false
                            pendingConfirmScene = null
                            consecutiveInactiveCount++
                            val pickupIdleDelay = AutoPickupPowerPolicy.computeStandbyDelayMs(
                                mode = SkipMode.PAUSED,
                                autoPickupEnabled = autoPickupEnabled,
                                touchYieldEnabled = autoPickupTouchYield,
                                isTouchingOrRecent = autoPickupTouchYield && !touchWatcher.isQuietAfterTouch(PICKUP_TOUCH_QUIET_MS),
                                consecutiveInactiveCount = consecutiveInactiveCount
                            )
                            awaitStandbyWait(pickupIdleDelay, wakeOnTouchLift = autoPickupTouchYield, sliceMs = 100L)
                            continue
                        } else {
                            pickingUpState.value = false
                            val needsConfirm = AutoPickupPowerPolicy.needsDialogueTransitionConfirmation(
                                previousScene = previousSceneType,
                                detectedScene = scene.sceneType,
                                confidence = scene.confidence
                            )
                            if (needsConfirm && pendingConfirmScene != scene.sceneType) {
                                pendingConfirmScene = scene.sceneType
                                burstCountRemaining = 0
                                detectedChoiceTarget = null
                                executingState.value = false
                                awaitWithTouchShield(110L, sliceMs = 30L)
                                continue
                            }
                            when (scene.sceneType) {
                                GenshinSkipEngine.SceneType.STANDARD_DIALOGUE -> {
                                    pendingConfirmScene = null
                                    detectedChoiceTarget = GenshinChoiceAndPickupVision.selectChoiceByRank(
                                        pills = frame.choices.pills,
                                        choiceRank = choiceRank
                                    )
                                    // Re-probe promptly after tapping an explicit choice pill so newly appeared options rank accurately
                                    burstCountRemaining = if (detectedChoiceTarget != null) {
                                        1
                                    } else {
                                        (680L / estCycleMs).toInt().coerceIn(3, 8)
                                    }
                                    consecutiveInactiveCount = 0
                                    executingState.value = true
                                }
                                GenshinSkipEngine.SceneType.BLACK_INTERSTITIAL,
                                GenshinSkipEngine.SceneType.SPECIAL_NARRATION -> {
                                    pendingConfirmScene = null
                                    detectedChoiceTarget = null
                                    if (skipNarrationScreens) {
                                        burstCountRemaining = (480L / estCycleMs).toInt().coerceIn(2, 4)
                                        consecutiveInactiveCount = 0
                                        executingState.value = true
                                    } else {
                                        burstCountRemaining = 0
                                        executingState.value = false
                                        consecutiveInactiveCount++
                                        awaitWithTouchShield(500L, sliceMs = 100L)
                                        continue
                                    }
                                }
                                else -> {
                                    pendingConfirmScene = null
                                    detectedChoiceTarget = null
                                    burstCountRemaining = 0
                                    executingState.value = false
                                    consecutiveInactiveCount += if (
                                        scene.sceneType == GenshinSkipEngine.SceneType.OPEN_WORLD && scene.confidence >= 0.99f
                                    ) 2 else 1
                                    val rawStandbyDelay = AutoPickupPowerPolicy.computeStandbyDelayMs(
                                        mode = SkipMode.AUTO,
                                        autoPickupEnabled = autoPickupEnabled,
                                        touchYieldEnabled = autoPickupTouchYield,
                                        isTouchingOrRecent = autoPickupTouchYield && !touchWatcher.isQuietAfterTouch(PICKUP_TOUCH_QUIET_MS),
                                        consecutiveInactiveCount = consecutiveInactiveCount
                                    )
                                    val standbyDelay = if (
                                        scene.sceneType == GenshinSkipEngine.SceneType.NPC_SERVICE_MENU &&
                                        !frame.choices.hasNpcServiceOrExitPill &&
                                        consecutiveInactiveCount <= 4
                                    ) {
                                        min(rawStandbyDelay, 250L)
                                    } else {
                                        rawStandbyDelay
                                    }
                                    awaitStandbyWait(
                                        durationMs = standbyDelay,
                                        wakeOnTouchLift = true,
                                        sliceMs = 100L
                                    )
                                    continue
                                }
                            }
                        }
                    }
                    if (directPickupTap == null) {
                        burstCountRemaining--
                    }
                } else if (current == SkipMode.MANUAL) {
                    pickingUpState.value = false
                    detectedChoiceTarget = null
                    executingState.value = true
                }

                if (shouldSuppressTappingNow()) {
                    executingState.value = false
                    pickingUpState.value = false
                    burstCountRemaining = 0
                    continue
                }

                val rawCoords = GenshinSkipEngine.resolveCoordinates(screenWidth, screenHeight)
                val rawTarget = if (directPickupTap != null) {
                    directPickupTap
                } else if (detectedChoiceTarget != null) {
                    detectedChoiceTarget
                } else if (
                    activeSceneType == GenshinSkipEngine.SceneType.BLACK_INTERSTITIAL ||
                    activeSceneType == GenshinSkipEngine.SceneType.SPECIAL_NARRATION
                ) {
                    rawCoords.narration
                } else if (current == SkipMode.MANUAL && !genshinVision) {
                    GameSkipProfileRegistry.computeManualTapTarget(
                        spec = ManualTapSpec(
                            pin1X = manualPin1X,
                            pin1Y = manualPin1Y,
                            pin2X = manualPin2X,
                            pin2Y = manualPin2Y,
                            useTwoPins = manualUseTwoPins,
                            touchYield = manualTouchYield,
                            speedMs = effSpeed,
                            manualTimeoutSec = manualTimeoutSec
                        ),
                        cycleIndex = cycleIndex,
                        screenWidth = screenWidth,
                        screenHeight = screenHeight
                    )
                } else if (current == SkipMode.MANUAL) {
                    val choiceTarget = if (targetChoiceBottom || choiceRank == 0) {
                        rawCoords.choice4
                    } else {
                        when (choiceRank) {
                            2 -> rawCoords.choice2
                            3 -> rawCoords.choice3
                            4, 5 -> rawCoords.choice4
                            else -> rawCoords.choice1
                        }
                    }
                    when (cycleIndex % 3) {
                        0 -> rawCoords.safeAdvance
                        1 -> choiceTarget
                        else -> rawCoords.narration
                    }
                } else {
                    rawCoords.safeAdvance
                }

                val activeOverlays = overlayRects.values.toList()
                val padPx = max(24, (min(screenWidth, screenHeight) * 28) / 1080)
                val safeTarget = GenshinSkipEngine.resolveTapAvoidingOverlays(
                    rawTarget, activeOverlays, screenWidth, screenHeight, padPx
                )

                if (((current == SkipMode.AUTO && genshinVision) || (current == SkipMode.MANUAL && !genshinVision && manualTouchYield)) &&
                    touchWatcher.isPhysicalFingerDown()
                ) {
                    burstCountRemaining = 0
                    pendingConfirmScene = null
                    executingState.value = false
                    pickingUpState.value = false
                    awaitStandbyWait(360L, wakeOnTouchLift = true, sliceMs = 60L)
                    continue
                }

                val elapsedMs = tapPipe.executeSingleTapSync(tapBin, safeTarget.x, safeTarget.y)
                cycleIndex++

                if (directPickupTap != null) {
                    val postPickupCooldown = AutoPickupPowerPolicy.computePostPickupCooldownMs(collectAllTapped)
                    awaitWithTouchShield(max(postPickupCooldown - elapsedMs, MIN_INTER_TAP_GAP_MS))
                } else {
                    val breatherMs = max(effSpeed - elapsedMs, MIN_INTER_TAP_GAP_MS)
                    awaitWithTouchShield(breatherMs)
                }
            }
        } finally {
            if (tapJobGeneration.get() == myGeneration) {
                executingState.value = false
                pickingUpState.value = false
                touchWatcher.stop()
                tapPipe.closeAsync()
                frameProbe.closeAsync()
                releaseVisionBuffers()
                if (modeState.value != SkipMode.PAUSED && !currentCoroutineContext().isActive) {
                    modeState.value = SkipMode.PAUSED
                    activeState.value = false
                    pausedState.value = true
                }
            }
        }

        if (tapJobGeneration.get() == myGeneration && modeState.value != SkipMode.PAUSED &&
            !AutoPickupPowerPolicy.shouldKeepLoopAliveInPaused(isEnabled, autoPickupEnabled, autoPickupPauseWithOverlay)
        ) {
            setMode(SkipMode.PAUSED)
        }
    }
}
