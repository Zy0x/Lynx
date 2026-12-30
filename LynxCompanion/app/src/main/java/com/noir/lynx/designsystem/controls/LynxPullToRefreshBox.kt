package com.noir.lynx.designsystem.controls

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * LynxPullToRefreshBox — Shared Material 3 pull-to-refresh wrapper.
 *
 * - Uses M3 Dark/Light semantic surfaces (`surfaceContainerHigh` / `primary`).
 * - Triggers light haptic feedback when user initiates a refresh.
 * - Safe alongside `HorizontalPager` and horizontal chip strips because M3
 *   `PullToRefreshBox` only reacts to vertical downward overscroll at top.
 * - Pass `enabled = false` whenever a live stream, recording, compilation,
 *   cleaning, flashing, drag gesture, or modal confirmation is active so the
 *   wrapper completely bypasses nested scroll interception.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LynxPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    if (!enabled) {
        Box(
            modifier = modifier,
            contentAlignment = contentAlignment,
            content = content
        )
        return
    }

    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val state = rememberPullToRefreshState()

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onRefresh()
        },
        state = state,
        modifier = modifier,
        contentAlignment = contentAlignment,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter),
                containerColor = cs.surfaceContainerHigh,
                color = cs.primary
            )
        },
        content = content
    )
}
