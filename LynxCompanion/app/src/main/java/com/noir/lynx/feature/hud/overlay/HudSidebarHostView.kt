package com.noir.lynx.feature.hud.overlay

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * Separates handle gestures (1× tap, 2× tap, long-press action or grab-drag, inward swipe)
 * from flexible repositioning (`EdgeDock` snap or 2D `FreeFloat`) and 1:1 drawer physics.
 * Multi-touch safe: `ACTION_POINTER_UP` routes through the same tap/double-tap dispatcher.
 */
internal class HudSidebarHostView(
    context: Context,
    private val sidebar: () -> Boolean,
    private val expanded: () -> Boolean,
    private val right: () -> Boolean,
    private val paged: () -> Boolean,
    private val onOpen: (Boolean) -> Unit,
    private val onDragStart: () -> Unit,
    private val onDrag: (Float, Float, Float) -> Unit,
    private val onDragEnd: () -> Unit,
    private val onDrawerDragStart: () -> Unit,
    private val onDrawerDrag: (Float) -> Unit,
    private val onDrawerRelease: (Float, Float) -> Unit,
    private val onDrawerCloseDrag: (Float) -> Unit,
    private val onDrawerCloseRelease: (Float, Float) -> Unit,
    private val onBoundsChanged: () -> Unit,
    private val onTouchInteracting: (Boolean) -> Unit = {},
    private val shouldCloseOnOutsideTouch: () -> Boolean = { true },
    private val singleTapAction: () -> String = { "sidebar" },
    private val doubleTapAction: () -> String = { "none" },
    private val longPressAction: () -> String = { "drag" },
    private val swipeInAction: () -> String = { "sidebar" },
    private val isFreeFloat: () -> Boolean = { false },
    private val isLocked: () -> Boolean = { false },
    private val onExecuteAction: (String) -> Unit = {},
    private val onDragStateChanged: (Boolean) -> Unit = {},
    private val onHandleTouch: () -> Unit = {}
) : FrameLayout(context) {
    private enum class Gesture { Pending, Forward, Drag, DrawerOpenDrag, DrawerCloseDrag, SwipeAction, LongActionFired }
    private var gesture = Gesture.Pending
    private var downX = 0f
    private var downY = 0f
    private var handle = false
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var cancelled = false
    private var movedBeyondSlop = false
    private val handler = Handler(Looper.getMainLooper())
    private var velocityTracker: VelocityTracker? = null
    private var pendingSingleTap: Runnable? = null
    private var lastTapUpMs = 0L

    private val hold = Runnable {
        if (gesture == Gesture.Pending && !expanded()) {
            val lpAction = longPressAction()
            if (lpAction == "drag") {
                if (!isLocked()) {
                    gesture = Gesture.Drag
                    cancelChild()
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    onDragStateChanged(true)
                }
            } else if (lpAction != "none") {
                gesture = Gesture.LongActionFired
                cancelChild()
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onExecuteAction(lpAction)
            }
        }
    }

    private fun cancelChild() {
        if (cancelled) return
        cancelled = true
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        super.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun dispatchCollapsedTap() {
        val dtAction = doubleTapAction()
        val stAction = singleTapAction()
        if (dtAction == "none") {
            if (stAction != "none") onExecuteAction(stAction)
            return
        }
        val now = SystemClock.uptimeMillis()
        val timeout = ViewConfiguration.getDoubleTapTimeout().toLong().coerceIn(200L, 280L)
        if (now - lastTapUpMs <= timeout) {
            pendingSingleTap?.let { handler.removeCallbacks(it) }
            pendingSingleTap = null
            lastTapUpMs = 0L
            onExecuteAction(dtAction)
        } else {
            lastTapUpMs = now
            val run = Runnable {
                pendingSingleTap = null
                lastTapUpMs = 0L
                if (!expanded() && stAction != "none") onExecuteAction(stAction)
            }
            pendingSingleTap?.let { handler.removeCallbacks(it) }
            pendingSingleTap = run
            handler.postDelayed(run, timeout)
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        if (changed) post(onBoundsChanged)
    }

    override fun onDetachedFromWindow() {
        onTouchInteracting(false)
        onDragStateChanged(false)
        handler.removeCallbacks(hold)
        pendingSingleTap?.let { handler.removeCallbacks(it) }
        pendingSingleTap = null
        velocityTracker?.recycle()
        velocityTracker = null
        super.onDetachedFromWindow()
    }

    private fun finishDragIfActive() {
        onDragStateChanged(false)
        onDragEnd()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            if (expanded() && shouldCloseOnOutsideTouch()) onOpen(false)
            return false
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { onTouchInteracting(true); onHandleTouch() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onTouchInteracting(false)
        }
        if (!sidebar()) return super.dispatchTouchEvent(event)

        if (velocityTracker == null) {
            velocityTracker = VelocityTracker.obtain()
        }
        velocityTracker?.addMovement(event)

        val density = resources.displayMetrics.density
        val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        val holdDelayMs = 220L
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                velocityTracker?.clear()
                velocityTracker?.addMovement(event)
                activePointerId = event.getPointerId(0)
                handler.removeCallbacks(hold)
                downX = event.rawX; downY = event.rawY; cancelled = false; movedBeyondSlop = false
                handle = if (isFreeFloat()) true else if (right()) event.x >= width - 48f * density else event.x <= 48f * density
                val onEdge = if (right()) event.x <= 48f * density else event.x >= width - 48f * density
                val header = (event.y <= 56f * density && event.x >= 48f * density && event.x <= width - 48f * density) || onEdge
                gesture = if (expanded() && !header) Gesture.Forward else Gesture.Pending
                if (!expanded()) { onDragStart(); handler.postDelayed(hold, holdDelayMs) }
                val handled = super.dispatchTouchEvent(event)
                return if (gesture == Gesture.Forward) handled else true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val actionIdx = event.actionIndex
                val px = event.getX(actionIdx)
                val py = event.getY(actionIdx)
                val onHandle = if (isFreeFloat()) true else if (right()) px >= width - 48f * density else px <= 48f * density
                if (onHandle && (!handle || activePointerId == MotionEvent.INVALID_POINTER_ID || gesture == Gesture.Forward)) {
                    activePointerId = event.getPointerId(actionIdx)
                    handler.removeCallbacks(hold)
                    downX = if (Build.VERSION.SDK_INT >= 29) event.getRawX(actionIdx) else event.rawX + (px - event.x)
                    downY = if (Build.VERSION.SDK_INT >= 29) event.getRawY(actionIdx) else event.rawY + (py - event.y)
                    handle = true; cancelled = false; movedBeyondSlop = false
                    gesture = Gesture.Pending
                    if (!expanded()) { onDragStart(); handler.postDelayed(hold, holdDelayMs) }
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val pointerIdx = if (activePointerId != MotionEvent.INVALID_POINTER_ID) event.findPointerIndex(activePointerId) else 0
                if (pointerIdx == -1) return super.dispatchTouchEvent(event)
                if (gesture == Gesture.Forward) return super.dispatchTouchEvent(event)

                val curRawX = if (Build.VERSION.SDK_INT >= 29) event.getRawX(pointerIdx) else event.rawX + (event.getX(pointerIdx) - event.x)
                val curRawY = if (Build.VERSION.SDK_INT >= 29) event.getRawY(pointerIdx) else event.rawY + (event.getY(pointerIdx) - event.y)
                val dx = curRawX - downX; val dy = curRawY - downY
                if (abs(dx) > slop * 1.4f || abs(dy) > slop * 1.4f) {
                    movedBeyondSlop = true
                }

                if (gesture == Gesture.Pending) {
                    if (expanded()) {
                        val outward = if (right()) dx else -dx
                        if (outward > slop && abs(dx) > abs(dy) * 0.8f) {
                            handler.removeCallbacks(hold); gesture = Gesture.DrawerCloseDrag; cancelChild()
                        }
                    } else if (!handle && paged() && abs(dx) > slop && abs(dx) > abs(dy) * 1.1f) {
                        handler.removeCallbacks(hold); gesture = Gesture.Forward
                        return super.dispatchTouchEvent(event)
                    } else {
                        val inward = if (right()) -dx else dx
                        val free = isFreeFloat()
                        val locked = isLocked()
                        val swAction = swipeInAction()
                        val inwardThreshold = maxOf(slop * (if (free) 1.7f else 1.25f), if (free) 26f * density else 16f * density)
                        // Diagonal drags (abs(dy) >= abs(dx) * 0.60f) favor repositioning instead of accidentally opening the drawer.
                        val isCrispHorizontalSwipe = inward >= inwardThreshold && inward > abs(dy) * (if (free) 1.5f else 1.25f)
                        val canSwipeIn = swAction != "none" && handle && isCrispHorizontalSwipe
                        val verticalDominant = if (free) {
                            abs(dy) > slop || inward < -slop
                        } else {
                            abs(dy) > slop && abs(dy) >= abs(dx) * 0.60f
                        }

                        if (canSwipeIn) {
                            handler.removeCallbacks(hold)
                            cancelChild()
                            if (swAction == "sidebar") {
                                gesture = Gesture.DrawerOpenDrag
                                onDrawerDragStart()
                            } else {
                                gesture = Gesture.SwipeAction
                            }
                        } else if (!locked && verticalDominant && (free || abs(dy) > slop || inward < -slop)) {
                            handler.removeCallbacks(hold)
                            gesture = Gesture.Drag
                            cancelChild()
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onDragStateChanged(true)
                        } else if (!locked && abs(dx) > slop && inward < -slop) {
                            handler.removeCallbacks(hold)
                            gesture = Gesture.Drag
                            cancelChild()
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onDragStateChanged(true)
                        }
                    }
                }

                if (gesture == Gesture.DrawerOpenDrag) {
                    val inward = if (right()) -dx else dx
                    onDrawerDrag(inward)
                    return true
                }
                if (gesture == Gesture.DrawerCloseDrag) {
                    val outward = if (right()) dx else -dx
                    onDrawerCloseDrag(outward)
                    return true
                }
                if (gesture == Gesture.Drag) { onDrag(dx, dy, curRawX); return true }
                if (gesture == Gesture.SwipeAction || gesture == Gesture.LongActionFired) return true
                return if (cancelled) true else super.dispatchTouchEvent(event)
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val actionIdx = event.actionIndex
                val pointerId = event.getPointerId(actionIdx)
                if (pointerId == activePointerId) {
                    handler.removeCallbacks(hold)
                    val curRawX = if (Build.VERSION.SDK_INT >= 29) event.getRawX(actionIdx) else event.rawX + (event.getX(actionIdx) - event.x)
                    val completed = gesture
                    gesture = Gesture.Pending
                    activePointerId = MotionEvent.INVALID_POINTER_ID

                    velocityTracker?.computeCurrentVelocity(1000)
                    val velX = velocityTracker?.xVelocity ?: 0f

                    when (completed) {
                        Gesture.DrawerOpenDrag -> {
                            val inward = if (right()) -(curRawX - downX) else (curRawX - downX)
                            val inwardVel = if (right()) -velX else velX
                            onDrawerRelease(inward, inwardVel)
                            return true
                        }
                        Gesture.DrawerCloseDrag -> {
                            val outward = if (right()) (curRawX - downX) else -(curRawX - downX)
                            val outwardVel = if (right()) velX else -velX
                            onDrawerCloseRelease(outward, outwardVel)
                            return true
                        }
                        Gesture.Drag -> {
                            finishDragIfActive()
                            return true
                        }
                        Gesture.SwipeAction -> {
                            val sw = swipeInAction()
                            if (sw != "none" && sw != "sidebar") onExecuteAction(sw)
                            return true
                        }
                        Gesture.LongActionFired -> return true
                        Gesture.Pending -> if (!expanded()) {
                            cancelChild()
                            // Never treat a dragged-on-locked-handle motion as an accidental tap.
                            if (!movedBeyondSlop) dispatchCollapsedTap()
                            return true
                        }
                        Gesture.Forward -> if (!expanded()) return super.dispatchTouchEvent(event)
                    }
                    return if (cancelled) true else super.dispatchTouchEvent(event)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(hold)
                val completed = gesture
                gesture = Gesture.Pending
                activePointerId = MotionEvent.INVALID_POINTER_ID

                velocityTracker?.computeCurrentVelocity(1000)
                val velX = velocityTracker?.xVelocity ?: 0f

                when (completed) {
                    Gesture.DrawerOpenDrag -> {
                        val inward = if (right()) -(event.rawX - downX) else (event.rawX - downX)
                        val inwardVel = if (right()) -velX else velX
                        onDrawerRelease(inward, inwardVel)
                        velocityTracker?.recycle(); velocityTracker = null
                        return true
                    }
                    Gesture.DrawerCloseDrag -> {
                        val outward = if (right()) (event.rawX - downX) else -(event.rawX - downX)
                        val outwardVel = if (right()) velX else -velX
                        onDrawerCloseRelease(outward, outwardVel)
                        velocityTracker?.recycle(); velocityTracker = null
                        return true
                    }
                    Gesture.Drag -> {
                        finishDragIfActive()
                        velocityTracker?.recycle(); velocityTracker = null
                        return true
                    }
                    Gesture.SwipeAction -> {
                        if (event.actionMasked == MotionEvent.ACTION_UP) {
                            val sw = swipeInAction()
                            if (sw != "none" && sw != "sidebar") onExecuteAction(sw)
                        }
                        velocityTracker?.recycle(); velocityTracker = null
                        return true
                    }
                    Gesture.LongActionFired -> {
                        velocityTracker?.recycle(); velocityTracker = null
                        return true
                    }
                    else -> {}
                }
                velocityTracker?.recycle()
                velocityTracker = null

                if (event.actionMasked == MotionEvent.ACTION_UP && !expanded() && completed == Gesture.Pending) {
                    cancelChild()
                    if (!movedBeyondSlop) dispatchCollapsedTap()
                    return true
                }
                if (event.actionMasked == MotionEvent.ACTION_UP && !expanded() && completed == Gesture.Forward) {
                    return super.dispatchTouchEvent(event)
                }
                return if (cancelled) true else super.dispatchTouchEvent(event)
            }
        }
        return super.dispatchTouchEvent(event)
    }
}
