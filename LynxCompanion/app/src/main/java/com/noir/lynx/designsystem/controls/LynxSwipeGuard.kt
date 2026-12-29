package com.noir.lynx.designsystem.controls

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Coordinates horizontal gesture ownership across nested `HorizontalPager`s, scrollable chip
 * rows, charts, sliders, and monospace log panes.
 *
 * Acquiring a lock disables ancestor pager horizontal dragging for the duration of the touch
 * while keeping clicks, inner horizontal scroll, and vertical parent scroll completely intact.
 */
@Stable
class LynxPagerSwipeGuard(
    private val parent: LynxPagerSwipeGuard? = null
) {
    private var lockCount by mutableIntStateOf(0)

    val isLocked: Boolean
        get() = lockCount > 0 || (parent?.isLocked == true)

    fun acquire(): () -> Unit {
        lockCount++
        val releaseParent = parent?.acquire()
        var released = false
        return {
            if (!released) {
                released = true
                if (lockCount > 0) lockCount--
                releaseParent?.invoke()
            }
        }
    }
}

val LocalLynxPagerSwipeGuard = staticCompositionLocalOf<LynxPagerSwipeGuard?> { null }

@Composable
fun rememberLynxPagerSwipeGuard(): LynxPagerSwipeGuard {
    val parent = LocalLynxPagerSwipeGuard.current
    return remember(parent) { LynxPagerSwipeGuard(parent) }
}

/**
 * Prevents enclosing `LynxTabPager` / `MainDashboard` / `DeviceInfoHubScreen` `HorizontalPager`s
 * from stealing horizontal drags originating inside this component.
 */
fun Modifier.guardParentPagerSwipe(enabled: Boolean = true): Modifier = composed {
    val guard = LocalLynxPagerSwipeGuard.current
    if (!enabled || guard == null) return@composed this

    var activeRelease: (() -> Unit)? = remember(guard) { null }
    DisposableEffect(guard, enabled) {
        onDispose {
            activeRelease?.invoke()
            activeRelease = null
        }
    }

    this.pointerInput(guard, enabled) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val release = guard.acquire()
            activeRelease = release
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                } while (event.changes.any { it.pressed })
            } finally {
                if (activeRelease === release) activeRelease = null
                release()
            }
        }
    }
}
