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

    @Volatile
    var currentForegroundPackage: String = ""

    @Volatile
    var isHudOpen: Boolean = false

    @Volatile
    var speedMs: Long = 350L

    @Volatile
    var targetChoiceBottom: Boolean = false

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

    // Reusable zero-GC vision scratch buffers (released immediately on PAUSED/stop)
    private val reusableHeaderBuf = ByteArray(16)
    private var reusableSkipBuf: ByteArray? = null
    private var reusableTopBandBuf: ByteArray? = null
    private var reusableBottomBandBuf: ByteArray? = null

    private fun releaseVisionBuffers() {
        reusableSkipBuf = null
        reusableTopBandBuf = null
        reusableBottomBandBuf = null
    }

    private var tapJob: Job? = null
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager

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
        customPackages: Set<String> = emptySet()
    ) {
        this.currentForegroundPackage = pkg
        this.isHudOpen = isHudOpen
        this.screenWidth = width
        this.screenHeight = height
        this.isEnabled = enabled
        this.speedMs = speedMs.coerceAtLeast(45L)
        this.targetChoiceBottom = targetChoiceBottom
        this.skipNarrationScreens = skipNarrationScreens
        this.hapticEnabled = hapticEnabled
        this.manualTimeoutSec = manualTimeoutSec.coerceIn(15, 300)
        this.customPackages = customPackages

        if (isHudOpen) {
            executingState.value = false
        }
        if (!enabled) {
            if (modeState.value != SkipMode.PAUSED) {
                setMode(SkipMode.PAUSED)
            }
        }
    }

    /** Immediately notifies the runner that the sidebar / classic HUD expanded or collapsed. */
    fun setHudOpenImmediate(open: Boolean) {
        this.isHudOpen = open
        if (open) {
            executingState.value = false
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
        if (modeState.value == SkipMode.PAUSED) return false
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

    private fun shouldSuppressTappingNow(): Boolean {
        val isScreenOn = powerManager?.isInteractive ?: true
        return !isScreenOn ||
            isHudOpen ||
            isTouchShieldActive() ||
            modeState.value == SkipMode.PAUSED ||
            !GenshinSkipEngine.isGameSupported(currentForegroundPackage, customPackages)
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
        if (modeState.value == mode && (tapJob?.isActive == true || mode == SkipMode.PAUSED)) return
        modeState.value = mode
        when (mode) {
            SkipMode.PAUSED -> {
                activeState.value = false
                pausedState.value = true
                executingState.value = false
                tapJob?.cancel()
                tapJob = null
                tapPipe.closeAsync()
                releaseVisionBuffers()
                triggerHaptic(25L)
            }
            SkipMode.AUTO -> {
                activeState.value = true
                pausedState.value = false
                executingState.value = false
                tapJob?.cancel()
                tapJob = scope.launch(Dispatchers.IO) { runTapLoop() }
                triggerHaptic(30L)
            }
            SkipMode.MANUAL -> {
                activeState.value = true
                pausedState.value = false
                executingState.value = true
                tapJob?.cancel()
                tapJob = scope.launch(Dispatchers.IO) { runTapLoop() }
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

    private suspend fun readExactBytes(stream: BufferedInputStream, target: ByteArray): Int {
        var total = 0
        while (total < target.size) {
            currentCoroutineContext().ensureActive()
            val r = stream.read(target, total, target.size - total)
            if (r <= 0) break
            total += r
        }
        return total
    }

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

    suspend fun probeScene(): GenshinSkipEngine.SceneClassification = withContext(Dispatchers.IO) {
        val prevPriority = runCatching {
            android.os.Process.getThreadPriority(android.os.Process.myTid())
        }.getOrNull()
        runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
        var proc: Process? = null
        try {
            val suBin = com.noir.lynx.data.LynxRepository.getSuBinary()
            // Run screencap at nice +10 so capture stays off Genshin's Big-core critical path
            proc = ProcessBuilder(suBin, "-c", "exec nice -n 10 screencap").start()
            val stream = BufferedInputStream(proc.inputStream, 65536)

            val headerBuf = reusableHeaderBuf
            if (readExactBytes(stream, headerBuf) < 16) {
                return@withContext GenshinSkipEngine.SceneClassification(
                    GenshinSkipEngine.SceneType.UNKNOWN, 0f, 0, 0, 0f, 0f
                )
            }

            val parsedHeader = GenshinSkipEngine.parseScreencapHeader(headerBuf)
            val frameW = parsedHeader?.width ?: max(screenWidth, screenHeight).coerceAtLeast(1280)
            val frameH = parsedHeader?.height ?: min(screenWidth, screenHeight).coerceAtLeast(720)
            val isBgra = parsedHeader?.isBgra == true

            // Do not probe landscape dialogue controls while display buffer is vertical
            if (frameW < frameH) {
                return@withContext GenshinSkipEngine.SceneClassification(
                    GenshinSkipEngine.SceneType.OPEN_WORLD, 0.90f, 0, 0, 0f, 0f
                )
            }

            val bandSpec = GenshinSkipEngine.calculateDialogueHeaderBand(frameW, frameH)
            val skipBuf = reusableSkipBuf ?: ByteArray(65536).also { reusableSkipBuf = it }
            val initialSkip = (bandSpec.bandStartByte - 16L).coerceAtLeast(0L)
            if (!skipExactBytes(stream, initialSkip, skipBuf)) {
                return@withContext GenshinSkipEngine.SceneClassification(
                    GenshinSkipEngine.SceneType.UNKNOWN, 0f, 0, 0, 0f, 0f
                )
            }

            val bandBuf = reusableTopBandBuf?.takeIf { it.size == bandSpec.bandBytes }
                ?: ByteArray(bandSpec.bandBytes).also { reusableTopBandBuf = it }
            if (readExactBytes(stream, bandBuf) < bandBuf.size) {
                return@withContext GenshinSkipEngine.SceneClassification(
                    GenshinSkipEngine.SceneType.UNKNOWN, 0f, 0, 0, 0f, 0f
                )
            }

            val bandMetrics = GenshinSkipEngine.evaluateDialogueHeaderBand(bandBuf, bandSpec, isBgra = isBgra)
            if (bandMetrics.isConfirmedDialogue && !bandMetrics.needsOpenWorldHpCheck) {
                return@withContext GenshinSkipEngine.SceneClassification(
                    GenshinSkipEngine.SceneType.STANDARD_DIALOGUE,
                    0.99f,
                    bandMetrics.peakDiscCreamMatches,
                    0,
                    bandMetrics.blackRatio,
                    bandMetrics.whiteRatio
                )
            }

            if (!bandMetrics.isConfirmedDialogue && bandMetrics.whiteRatio > 0.96f) {
                return@withContext GenshinSkipEngine.SceneClassification(
                    GenshinSkipEngine.SceneType.WHITE_LOADING,
                    0.99f,
                    bandMetrics.peakDiscCreamMatches,
                    0,
                    bandMetrics.blackRatio,
                    bandMetrics.whiteRatio
                )
            }

            // Stage 2 Probe: Advance down the stream to the bottom band (85%..97.2% H) to verify
            // Open-World HP Bar Shield, Black-Screen Interstitials, and Special CG Cutscene prompts.
            val bottomSpec = GenshinSkipEngine.calculateBottomSceneBand(frameW, frameH)
            val gapToBottom = (bottomSpec.bandStartByte - bandSpec.bandEndByte).coerceAtLeast(0L)
            if (!skipExactBytes(stream, gapToBottom, skipBuf)) {
                val fallbackType = if (bandMetrics.isConfirmedDialogue) {
                    GenshinSkipEngine.SceneType.STANDARD_DIALOGUE
                } else {
                    GenshinSkipEngine.SceneType.OPEN_WORLD
                }
                return@withContext GenshinSkipEngine.SceneClassification(
                    fallbackType, 0.80f, bandMetrics.peakDiscCreamMatches, 0, bandMetrics.blackRatio, bandMetrics.whiteRatio
                )
            }

            val bottomBuf = reusableBottomBandBuf?.takeIf { it.size == bottomSpec.bandBytes }
                ?: ByteArray(bottomSpec.bandBytes).also { reusableBottomBandBuf = it }
            if (readExactBytes(stream, bottomBuf) < bottomBuf.size) {
                val fallbackType = if (bandMetrics.isConfirmedDialogue) {
                    GenshinSkipEngine.SceneType.STANDARD_DIALOGUE
                } else {
                    GenshinSkipEngine.SceneType.OPEN_WORLD
                }
                return@withContext GenshinSkipEngine.SceneClassification(
                    fallbackType, 0.80f, bandMetrics.peakDiscCreamMatches, 0, bandMetrics.blackRatio, bandMetrics.whiteRatio
                )
            }

            val bottomMetrics = GenshinSkipEngine.evaluateBottomSceneBand(bottomBuf, bottomSpec, isBgra = isBgra)
            if (bottomMetrics.hasOpenWorldHpBar) {
                return@withContext GenshinSkipEngine.SceneClassification(
                    GenshinSkipEngine.SceneType.OPEN_WORLD,
                    0.99f,
                    bandMetrics.peakDiscCreamMatches,
                    bottomMetrics.promptGoldPixels,
                    bandMetrics.blackRatio,
                    bandMetrics.whiteRatio
                )
            }

            if (bandMetrics.isConfirmedDialogue) {
                return@withContext GenshinSkipEngine.SceneClassification(
                    GenshinSkipEngine.SceneType.STANDARD_DIALOGUE,
                    0.98f,
                    bandMetrics.peakDiscCreamMatches,
                    bottomMetrics.diamondGoldPixels,
                    bandMetrics.blackRatio,
                    bandMetrics.whiteRatio
                )
            }

            if (bandMetrics.blackRatio >= 0.80f && bottomMetrics.isConfirmedBlackInterstitial) {
                return@withContext GenshinSkipEngine.SceneClassification(
                    GenshinSkipEngine.SceneType.BLACK_INTERSTITIAL,
                    0.99f,
                    bandMetrics.peakDiscCreamMatches,
                    bottomMetrics.promptGoldPixels + bottomMetrics.diamondGoldPixels,
                    bandMetrics.blackRatio,
                    bandMetrics.whiteRatio
                )
            }

            if (bottomMetrics.isConfirmedSpecialNarration) {
                return@withContext GenshinSkipEngine.SceneClassification(
                    GenshinSkipEngine.SceneType.SPECIAL_NARRATION,
                    0.98f,
                    bandMetrics.peakDiscCreamMatches,
                    bottomMetrics.promptGoldPixels + bottomMetrics.diamondGoldPixels,
                    bandMetrics.blackRatio,
                    bandMetrics.whiteRatio
                )
            }

            if (bandMetrics.whiteRatio > 0.85f) {
                return@withContext GenshinSkipEngine.SceneClassification(
                    GenshinSkipEngine.SceneType.WHITE_LOADING,
                    0.95f,
                    bandMetrics.peakDiscCreamMatches,
                    0,
                    bandMetrics.blackRatio,
                    bandMetrics.whiteRatio
                )
            }

            return@withContext GenshinSkipEngine.SceneClassification(
                GenshinSkipEngine.SceneType.OPEN_WORLD,
                0.92f,
                bandMetrics.peakDiscCreamMatches,
                bottomMetrics.promptGoldPixels,
                bandMetrics.blackRatio,
                bandMetrics.whiteRatio
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            return@withContext GenshinSkipEngine.SceneClassification(
                GenshinSkipEngine.SceneType.UNKNOWN, 0f, 0, 0, 0f, 0f
            )
        } finally {
            runCatching { proc?.destroy() }
            if (prevPriority != null) {
                runCatching { android.os.Process.setThreadPriority(prevPriority) }
            }
        }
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

    private suspend fun runTapLoop() {
        val maxContinuousManualMs = (manualTimeoutSec.coerceIn(15, 300) * 1000L) // Customizable safety shield for manual burst mode
        val manualStartTime = System.currentTimeMillis()
        var cycleIndex = 0
        var consecutiveInactiveCount = 0
        var burstCountRemaining = 0
        var activeSceneType = GenshinSkipEngine.SceneType.UNKNOWN
        val tapBin = if (Build.VERSION.SDK_INT >= 29) "cmd input tap" else "input tap"

        try {
            while (modeState.value != SkipMode.PAUSED && currentCoroutineContext().isActive) {
                if (shouldSuppressTappingNow()) {
                    executingState.value = false
                    burstCountRemaining = 0
                    delay(if (isTouchShieldActive()) 60L else 250L)
                    continue
                }

                val current = modeState.value

                // Safety timeout: automatically stop tapping after 60s in MANUAL mode to protect open-world gameplay
                if (current == SkipMode.MANUAL && (System.currentTimeMillis() - manualStartTime > maxContinuousManualMs)) {
                    setMode(SkipMode.PAUSED)
                    break
                }

                val effSpeed = speedMs.coerceAtLeast(45L)
                val estCycleMs = max(effSpeed, EST_TAP_EXEC_MS + MIN_INTER_TAP_GAP_MS)

                if (current == SkipMode.AUTO) {
                    if (burstCountRemaining <= 0) {
                        val scene = probeScene()
                        if (shouldSuppressTappingNow()) {
                            executingState.value = false
                            continue
                        }
                        activeSceneType = scene.sceneType
                        when (scene.sceneType) {
                            GenshinSkipEngine.SceneType.STANDARD_DIALOGUE -> {
                                burstCountRemaining = (680L / estCycleMs).toInt().coerceIn(4, 10)
                                consecutiveInactiveCount = 0
                                executingState.value = true
                            }
                            GenshinSkipEngine.SceneType.BLACK_INTERSTITIAL,
                            GenshinSkipEngine.SceneType.SPECIAL_NARRATION -> {
                                if (skipNarrationScreens) {
                                    burstCountRemaining = (480L / estCycleMs).toInt().coerceIn(2, 4)
                                    consecutiveInactiveCount = 0
                                    executingState.value = true
                                } else {
                                    burstCountRemaining = 0
                                    executingState.value = false
                                    consecutiveInactiveCount++
                                    awaitWithTouchShield(450L, sliceMs = 100L)
                                    continue
                                }
                            }
                            else -> {
                                burstCountRemaining = 0
                                executingState.value = false
                                // Confirmed open-world HP bar accelerates into quiet polling faster to keep combat stutter-free
                                consecutiveInactiveCount += if (
                                    scene.sceneType == GenshinSkipEngine.SceneType.OPEN_WORLD && scene.confidence >= 0.99f
                                ) 2 else 1
                                val standbyDelay = when {
                                    consecutiveInactiveCount <= 2 -> 260L
                                    consecutiveInactiveCount <= 6 -> 520L
                                    consecutiveInactiveCount <= 14 -> 950L
                                    else -> 1450L
                                }
                                awaitWithTouchShield(standbyDelay, sliceMs = 100L)
                                continue
                            }
                        }
                    }
                    burstCountRemaining--
                } else if (current == SkipMode.MANUAL) {
                    executingState.value = true
                }

                // Double-check touch/HUD shield right before synchronous tap execution
                if (shouldSuppressTappingNow()) {
                    executingState.value = false
                    burstCountRemaining = 0
                    continue
                }

                val rawCoords = GenshinSkipEngine.resolveCoordinates(screenWidth, screenHeight)
                val choiceTarget = if (targetChoiceBottom) {
                    when (cycleIndex % 4) {
                        0 -> rawCoords.choice4
                        1 -> rawCoords.choice3
                        2 -> rawCoords.choice2
                        else -> rawCoords.choice1
                    }
                } else {
                    when (cycleIndex % 4) {
                        0 -> rawCoords.choice2
                        1 -> rawCoords.choice1
                        2 -> rawCoords.choice3
                        else -> rawCoords.choice4
                    }
                }

                val rawTarget = if (
                    activeSceneType == GenshinSkipEngine.SceneType.BLACK_INTERSTITIAL ||
                    activeSceneType == GenshinSkipEngine.SceneType.SPECIAL_NARRATION
                ) {
                    rawCoords.narration
                } else {
                    when (cycleIndex % 3) {
                        0 -> rawCoords.safeAdvance
                        1 -> choiceTarget
                        else -> rawCoords.narration
                    }
                }

                val activeOverlays = overlayRects.values.toList()
                val padPx = max(24, (min(screenWidth, screenHeight) * 28) / 1080)
                val safeTarget = GenshinSkipEngine.resolveTapAvoidingOverlays(
                    rawTarget, activeOverlays, screenWidth, screenHeight, padPx
                )

                val elapsedMs = tapPipe.executeSingleTapSync(tapBin, safeTarget.x, safeTarget.y)
                cycleIndex++

                // Always leave a genuine inter-tap quiet breather window so human overlay touches never starve
                val breatherMs = max(effSpeed - elapsedMs, MIN_INTER_TAP_GAP_MS)
                awaitWithTouchShield(breatherMs)
            }
        } finally {
            executingState.value = false
            tapPipe.closeAsync()
            releaseVisionBuffers()
            if (modeState.value != SkipMode.PAUSED && !currentCoroutineContext().isActive) {
                modeState.value = SkipMode.PAUSED
                activeState.value = false
                pausedState.value = true
            }
        }

        if (modeState.value != SkipMode.PAUSED) {
            setMode(SkipMode.PAUSED)
        }
    }
}
