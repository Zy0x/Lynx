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
import java.io.BufferedInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min

/**
 * Ultra-low overhead, lag-free Dialogue Auto-Skip Runner.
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

    private fun launchTapLoop() {
        val gen = tapJobGeneration.incrementAndGet()
        tapJob?.cancel()
        tapJob = scope.launch(Dispatchers.IO) { runTapLoop(gen) }
    }

    private fun cancelTapLoop() {
        tapJobGeneration.incrementAndGet()
        pickingUpState.value = false
        executingState.value = false
        tapJob?.cancel()
        tapJob = null
        tapPipe.closeAsync()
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
        autoPickupCollectAll: Boolean = true
    ) {
        this.currentForegroundPackage = pkg
        this.isHudOpen = isHudOpen
        this.screenWidth = width
        this.screenHeight = height
        this.isEnabled = enabled
        this.speedMs = speedMs.coerceAtLeast(45L)
        this.targetChoiceBottom = (choiceRank == 0) || targetChoiceBottom
        this.choiceRank = choiceRank.coerceIn(0, 5)
        this.autoPickupEnabled = autoPickupEnabled
        this.autoPickupCollectAll = autoPickupCollectAll
        this.skipNarrationScreens = skipNarrationScreens
        this.hapticEnabled = hapticEnabled
        this.manualTimeoutSec = manualTimeoutSec.coerceIn(15, 300)
        this.customPackages = customPackages

        if (isHudOpen) {
            executingState.value = false
            pickingUpState.value = false
        }
        if (!enabled) {
            if (modeState.value != SkipMode.PAUSED) {
                setMode(SkipMode.PAUSED)
            } else {
                cancelTapLoop()
            }
        } else if (autoPickupEnabled && modeState.value == SkipMode.PAUSED && tapJob?.isActive != true) {
            launchTapLoop()
        } else if (!autoPickupEnabled && modeState.value == SkipMode.PAUSED && tapJob?.isActive == true) {
            cancelTapLoop()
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
        if (modeState.value == SkipMode.PAUSED && !autoPickupEnabled) return false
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
            !GenshinSkipEngine.isGameSupported(currentForegroundPackage, customPackages)
    }

    private fun shouldSuppressTappingNow(): Boolean {
        val hasActiveWork = modeState.value != SkipMode.PAUSED || autoPickupEnabled
        return shouldSuppressAutomationBase() || !hasActiveWork
    }

    private var lastActiveMode: SkipMode = SkipMode.MANUAL

    /**
     * Manual user toggle via floating trigger pill.
     * Cycles through operational modes alternating through Pause:
     * [SkipMode.AUTO] -> [SkipMode.PAUSED] -> [SkipMode.MANUAL] (NonStop) -> [SkipMode.PAUSED] -> [SkipMode.AUTO] ...
     */
    fun toggle() {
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
        setMode(SkipMode.AUTO)
    }

    fun stop() {
        setMode(SkipMode.PAUSED)
    }

    fun setMode(mode: SkipMode) {
        if (modeState.value == mode && (tapJob?.isActive == true || (mode == SkipMode.PAUSED && !autoPickupEnabled))) return
        modeState.value = mode
        when (mode) {
            SkipMode.PAUSED -> {
                activeState.value = false
                pausedState.value = true
                executingState.value = false
                pickingUpState.value = false
                if (!isEnabled || !autoPickupEnabled) {
                    cancelTapLoop()
                } else if (tapJob?.isActive != true) {
                    launchTapLoop()
                }
                triggerHaptic(25L)
            }
            SkipMode.AUTO -> {
                activeState.value = true
                pausedState.value = false
                executingState.value = false
                if (tapJob?.isActive != true) {
                    launchTapLoop()
                }
                triggerHaptic(30L)
            }
            SkipMode.MANUAL -> {
                activeState.value = true
                pausedState.value = false
                executingState.value = true
                if (tapJob?.isActive != true) {
                    launchTapLoop()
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

    private suspend fun readExactBytesRange(stream: BufferedInputStream, target: ByteArray, offset: Int, length: Int): Int {
        var total = 0
        while (total < length) {
            currentCoroutineContext().ensureActive()
            val r = stream.read(target, offset + total, length - total)
            if (r <= 0) break
            total += r
        }
        return total
    }

    private suspend fun readExactBytes(stream: BufferedInputStream, target: ByteArray): Int =
        readExactBytesRange(stream, target, 0, target.size)

    private suspend fun skipExactBytes(stream: BufferedInputStream, bytesToSkip: Long, scratch: ByteArray): Boolean {
        var skipped = 0L
        while (skipped < bytesToSkip) {
            currentCoroutineContext().ensureActive()
            val toRead = minOf(scratch.size.toLong(), bytesToSkip - skipped).toInt()
            val r = stream.read(scratch, 0, toRead)
            if (r <= 0) return false
            skipped += r
        }
        return true
    }

    suspend fun probeFrame(includeMidScan: Boolean = true): GenshinSkipEngine.FrameVisionResult = withContext(Dispatchers.IO) {
        val prevPriority = runCatching {
            android.os.Process.getThreadPriority(android.os.Process.myTid())
        }.getOrNull()
        runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
        var proc: Process? = null
        try {
            val suBin = com.noir.lynx.data.LynxRepository.getSuBinary()
            proc = ProcessBuilder(suBin, "-c", "exec nice -n 10 screencap").start()
            val stream = BufferedInputStream(proc.inputStream, 65536)

            val headerBuf = reusableHeaderBuf
            if (readExactBytes(stream, headerBuf) < 16) {
                return@withContext GenshinSkipEngine.FrameVisionResult(
                    GenshinSkipEngine.SceneClassification(GenshinSkipEngine.SceneType.UNKNOWN, 0f, 0, 0, 0f, 0f)
                )
            }

            val parsedHeader = GenshinSkipEngine.parseScreencapHeader(headerBuf)
            val frameW = parsedHeader?.width ?: max(screenWidth, screenHeight).coerceAtLeast(1280)
            val frameH = parsedHeader?.height ?: min(screenWidth, screenHeight).coerceAtLeast(720)
            val isBgra = parsedHeader?.isBgra == true

            if (frameW < frameH) {
                return@withContext GenshinSkipEngine.FrameVisionResult(
                    GenshinSkipEngine.SceneClassification(GenshinSkipEngine.SceneType.OPEN_WORLD, 0.95f, 0, 0, 0f, 0f)
                )
            }

            // 1. Read upper header band (y = 0..100*s) once for both legacy disc geometry and V5 opacity/NPC checks
            val hdrOpacitySpec = GenshinSkipEngine.calculateHeaderOpacityBand(frameW, frameH)
            val hdrFullBuf = reusableHeaderFullBuf?.takeIf { it.size == hdrOpacitySpec.bandBytes }
                ?: ByteArray(hdrOpacitySpec.bandBytes).also { reusableHeaderFullBuf = it }
            if (readExactBytes(stream, hdrFullBuf) < hdrFullBuf.size) {
                return@withContext GenshinSkipEngine.FrameVisionResult(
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
                return@withContext GenshinSkipEngine.FrameVisionResult(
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

            // Early fast-exit NPC service menu detection before reading mid/bottom frame slices
            if (headerOpacity.isAsymmetricNpcServiceMenu) {
                return@withContext GenshinSkipEngine.FrameVisionResult(
                    GenshinSkipEngine.SceneClassification(
                        GenshinSkipEngine.SceneType.NPC_SERVICE_MENU,
                        0.98f,
                        bandMetrics.peakDiscCreamMatches,
                        0,
                        bandMetrics.blackRatio,
                        bandMetrics.whiteRatio
                    )
                )
            }

            // Determine whether mid-band pixels are needed (dialogue choice scan OR open-world pickup scan)
            val skipBuf = reusableSkipBuf ?: ByteArray(65536).also { reusableSkipBuf = it }
            val uiScaleH = min(frameH.toFloat(), frameW.toFloat() * 9f / 16f)
            val scaleSq = max(0.45f, (uiScaleH / 1080f) * (uiScaleH / 1080f))
            val headerLooksDialogue = headerOpacity.dimmedDiscCount >= 4 ||
                (headerOpacity.autoCreamPixels >= (700f * scaleSq).toInt() &&
                    (bandMetrics.isConfirmedDialogue || bandMetrics.discCount >= 3))

            val midSpec = GenshinSkipEngine.calculateMidSceneBand(frameW, frameH)
            val bottomSpec = GenshinSkipEngine.calculateExpandedBottomSceneBand(frameW, frameH)

            val needMidBytes = includeMidScan && (autoPickupEnabled || headerLooksDialogue)
            var midBuf: ByteArray? = null
            var streamBytePos = hdrOpacitySpec.bandEndByte
            if (needMidBytes) {
                val skipToMid = (midSpec.bandStartByte - streamBytePos).coerceAtLeast(0L)
                if (!skipExactBytes(stream, skipToMid, skipBuf)) {
                    return@withContext GenshinSkipEngine.FrameVisionResult(
                        GenshinSkipEngine.SceneClassification(GenshinSkipEngine.SceneType.OPEN_WORLD, 0.90f, 0, 0, 0f, 0f)
                    )
                }
                val allocatedMid = reusableMidBandBuf?.takeIf { it.size == midSpec.bandBytes }
                    ?: ByteArray(midSpec.bandBytes).also { reusableMidBandBuf = it }
                if (readExactBytes(stream, allocatedMid) < allocatedMid.size) {
                    return@withContext GenshinSkipEngine.FrameVisionResult(
                        GenshinSkipEngine.SceneClassification(GenshinSkipEngine.SceneType.OPEN_WORLD, 0.90f, 0, 0, 0f, 0f)
                    )
                }
                midBuf = allocatedMid
                streamBytePos = midSpec.bandEndByte
            }

            // 3. Expanded bottom band (68%..97.2% H): reuses overlapping rows (68%..74%) from midBuf so stream never underflows
            val bottomBuf = reusableBottomBandBuf?.takeIf { it.size == bottomSpec.bandBytes }
                ?: ByteArray(bottomSpec.bandBytes).also { reusableBottomBandBuf = it }
            val bottomOk = GenshinSkipEngine.assembleBottomBandFromStream(
                currentStreamBytePos = streamBytePos,
                midBuf = midBuf,
                midSpec = midSpec,
                bottomSpec = bottomSpec,
                bottomBuf = bottomBuf,
                skipBytes = { bytes -> skipExactBytes(stream, bytes, skipBuf) },
                readInto = { target, offset, len -> readExactBytesRange(stream, target, offset, len) }
            )
            if (!bottomOk) {
                return@withContext GenshinSkipEngine.FrameVisionResult(
                    GenshinSkipEngine.SceneClassification(GenshinSkipEngine.SceneType.OPEN_WORLD, 0.90f, 0, 0, 0f, 0f)
                )
            }

            val bottomMetrics = GenshinSkipEngine.evaluateBottomSceneBand(bottomBuf, bottomSpec, isBgra = isBgra)
            val bottomAnchor = GenshinSkipEngine.evaluateBottomDialogueAnchor(bottomBuf, bottomSpec, isBgra = isBgra)
            val classification = GenshinSkipEngine.classifySceneV5(
                frameWidth = frameW,
                frameHeight = frameH,
                headerMetrics = bandMetrics,
                headerOpacity = headerOpacity,
                bottomMetrics = bottomMetrics,
                bottomAnchor = bottomAnchor
            )

            val choices = if (classification.sceneType == GenshinSkipEngine.SceneType.STANDARD_DIALOGUE && midBuf != null) {
                GenshinChoiceAndPickupVision.evaluateDialogueChoices(midBuf, midSpec, isBgra = isBgra)
            } else {
                GenshinChoiceAndPickupVision.ChoiceScanResult(emptyList())
            }

            val pickups = if (classification.sceneType == GenshinSkipEngine.SceneType.OPEN_WORLD &&
                bottomMetrics.hasOpenWorldHpBar &&
                autoPickupEnabled &&
                midBuf != null
            ) {
                GenshinChoiceAndPickupVision.evaluateOpenWorldPickups(midBuf, midSpec, isBgra = isBgra)
            } else {
                GenshinChoiceAndPickupVision.PickupScanResult(emptyList(), 0)
            }

            return@withContext GenshinSkipEngine.FrameVisionResult(classification, choices, pickups)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            return@withContext GenshinSkipEngine.FrameVisionResult(
                GenshinSkipEngine.SceneClassification(GenshinSkipEngine.SceneType.UNKNOWN, 0f, 0, 0, 0f, 0f)
            )
        } finally {
            runCatching { proc?.destroy() }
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
     * Waits up to [durationMs] while aborting promptly if an overlay touch, HUD open,
     * or PAUSED state transition interrupts tapping.
     */
    private suspend fun awaitWithTouchShield(durationMs: Long, sliceMs: Long = 25L): Boolean {
        var remaining = durationMs.coerceAtLeast(0L)
        val step = sliceMs.coerceAtLeast(25L)
        while (remaining > 0L && currentCoroutineContext().isActive) {
            if (shouldSuppressTappingNow()) return false
            val slice = min(step, remaining)
            delay(slice)
            remaining -= slice
        }
        return !shouldSuppressTappingNow() && currentCoroutineContext().isActive
    }

    private suspend fun runTapLoop(myGeneration: Long) {
        val maxContinuousManualMs = (manualTimeoutSec.coerceIn(15, 300) * 1000L)
        val manualStartTime = System.currentTimeMillis()
        var cycleIndex = 0
        var consecutiveInactiveCount = 0
        var burstCountRemaining = 0
        var activeSceneType = GenshinSkipEngine.SceneType.UNKNOWN
        var detectedChoiceTarget: GenshinSkipEngine.TapTarget? = null
        val tapBin = if (Build.VERSION.SDK_INT >= 29) "cmd input tap" else "input tap"

        try {
            while ((modeState.value != SkipMode.PAUSED || (isEnabled && autoPickupEnabled)) &&
                currentCoroutineContext().isActive
            ) {
                if (shouldSuppressTappingNow()) {
                    executingState.value = false
                    pickingUpState.value = false
                    burstCountRemaining = 0
                    detectedChoiceTarget = null
                    delay(if (isTouchShieldActive()) 60L else 250L)
                    continue
                }

                val current = modeState.value

                if (current == SkipMode.MANUAL && (System.currentTimeMillis() - manualStartTime > maxContinuousManualMs)) {
                    setMode(SkipMode.PAUSED)
                    break
                }

                val effSpeed = speedMs.coerceAtLeast(45L)
                val estCycleMs = max(effSpeed, EST_TAP_EXEC_MS + MIN_INTER_TAP_GAP_MS)
                var directPickupTap: GenshinSkipEngine.TapTarget? = null

                if (current == SkipMode.AUTO || (current == SkipMode.PAUSED && autoPickupEnabled)) {
                    if (burstCountRemaining <= 0) {
                        val frame = probeFrame(includeMidScan = true)
                        if (shouldSuppressTappingNow()) {
                            executingState.value = false
                            pickingUpState.value = false
                            continue
                        }
                        val scene = frame.classification
                        activeSceneType = scene.sceneType

                        if (autoPickupEnabled &&
                            scene.sceneType == GenshinSkipEngine.SceneType.OPEN_WORLD &&
                            frame.pickups.hasLoot
                        ) {
                            directPickupTap = GenshinChoiceAndPickupVision.resolvePickupTapTarget(
                                result = frame.pickups,
                                collectAll = autoPickupCollectAll,
                                frameWidth = screenWidth,
                                frameHeight = screenHeight
                            )
                        }

                        if (directPickupTap != null) {
                            executingState.value = false
                            pickingUpState.value = true
                            consecutiveInactiveCount = 0
                            detectedChoiceTarget = null
                            burstCountRemaining = 0
                        } else if (current == SkipMode.PAUSED) {
                            executingState.value = false
                            pickingUpState.value = false
                            consecutiveInactiveCount++
                            val pickupIdleDelay = when {
                                consecutiveInactiveCount <= 3 -> 480L
                                consecutiveInactiveCount <= 10 -> 800L
                                else -> 1150L
                            }
                            awaitWithTouchShield(pickupIdleDelay, sliceMs = 100L)
                            continue
                        } else {
                            pickingUpState.value = false
                            when (scene.sceneType) {
                                GenshinSkipEngine.SceneType.STANDARD_DIALOGUE -> {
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
                                    detectedChoiceTarget = null
                                    burstCountRemaining = 0
                                    executingState.value = false
                                    consecutiveInactiveCount += if (
                                        scene.sceneType == GenshinSkipEngine.SceneType.OPEN_WORLD && scene.confidence >= 0.99f
                                    ) 2 else 1
                                    val standbyDelay = if (autoPickupEnabled) {
                                        when {
                                            consecutiveInactiveCount <= 2 -> 420L
                                            consecutiveInactiveCount <= 8 -> 750L
                                            else -> 1050L
                                        }
                                    } else {
                                        when {
                                            consecutiveInactiveCount <= 2 -> 320L
                                            consecutiveInactiveCount <= 6 -> 750L
                                            consecutiveInactiveCount <= 12 -> 1400L
                                            else -> 2200L
                                        }
                                    }
                                    awaitWithTouchShield(standbyDelay, sliceMs = 100L)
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
                    detectedChoiceTarget!!
                } else if (
                    activeSceneType == GenshinSkipEngine.SceneType.BLACK_INTERSTITIAL ||
                    activeSceneType == GenshinSkipEngine.SceneType.SPECIAL_NARRATION
                ) {
                    rawCoords.narration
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

                val elapsedMs = tapPipe.executeSingleTapSync(tapBin, safeTarget.x, safeTarget.y)
                cycleIndex++

                if (directPickupTap != null) {
                    awaitWithTouchShield(max(150L - elapsedMs, MIN_INTER_TAP_GAP_MS))
                } else {
                    val breatherMs = max(effSpeed - elapsedMs, MIN_INTER_TAP_GAP_MS)
                    awaitWithTouchShield(breatherMs)
                }
            }
        } finally {
            if (tapJobGeneration.get() == myGeneration) {
                executingState.value = false
                pickingUpState.value = false
                tapPipe.closeAsync()
                releaseVisionBuffers()
                if (modeState.value != SkipMode.PAUSED && !currentCoroutineContext().isActive) {
                    modeState.value = SkipMode.PAUSED
                    activeState.value = false
                    pausedState.value = true
                }
            }
        }

        if (tapJobGeneration.get() == myGeneration && modeState.value != SkipMode.PAUSED && !autoPickupEnabled) {
            setMode(SkipMode.PAUSED)
        }
    }
}
