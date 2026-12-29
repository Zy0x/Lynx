package com.noir.lynx.designsystem.controls

import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.launch

/**
 * LynxTabPager — High-precision swipeable tab container for subscreen navigation.
 *
 * Architecture & Features:
 * 1. Synchronized Indicator: Real-time synchronization between active tab index and pager state.
 * 2. Gesture Priority: SafeSlider pointer consumption prevents horizontal pager swipe during active slider dragging.
 * 3. Haptic Feedback: Micro-haptic tick upon settling on a target page.
 * 4. Preserved Scroll State: Each page retains independent vertical scroll offsets without jump/reset.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LynxTabPager(
    pageCount: Int,
    selectedPage: Int,
    onPageSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    userScrollEnabled: Boolean = true,
    tabRow: @Composable ((selectedPage: Int, onSelectPage: (Int) -> Unit) -> Unit)? = null,
    content: @Composable (page: Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val swipeGuard = rememberLynxPagerSwipeGuard()

    val safeCount = pageCount.coerceAtLeast(1)
    val initialIndex = selectedPage.coerceIn(0, safeCount - 1)
    val latestSelected by rememberUpdatedState(selectedPage)
    var programmaticTarget by remember { mutableStateOf<Int?>(null) }

    val pagerState = rememberPagerState(
        initialPage = initialIndex,
        pageCount = { safeCount }
    )

    // Synchronize external tab clicks to animated page scrolling without racing gesture settling
    LaunchedEffect(selectedPage) {
        val target = selectedPage.coerceIn(0, safeCount - 1)
        if (target != pagerState.currentPage) {
            programmaticTarget = target
            try {
                pagerState.animateScrollToPage(
                    page = target,
                    animationSpec = tween(durationMillis = 220)
                )
            } finally {
                if (programmaticTarget == target) programmaticTarget = null
            }
        }
    }

    // Synchronize settled page from gesture swipe back to parent with haptic confirmation
    LaunchedEffect(pagerState.settledPage, pagerState.isScrollInProgress) {
        val settled = pagerState.settledPage.coerceIn(0, safeCount - 1)
        if (!pagerState.isScrollInProgress &&
            programmaticTarget == null &&
            settled != latestSelected
        ) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onPageSelected(settled)
        }
    }

    CompositionLocalProvider(LocalLynxPagerSwipeGuard provides swipeGuard) {
        Column(modifier = modifier.fillMaxSize()) {
            tabRow?.invoke(pagerState.currentPage) { targetPage ->
                val target = targetPage.coerceIn(0, safeCount - 1)
                if (target != pagerState.currentPage) {
                    coroutineScope.launch {
                        programmaticTarget = target
                        try {
                            pagerState.animateScrollToPage(
                                page = target,
                                animationSpec = tween(durationMillis = 220)
                            )
                        } finally {
                            if (programmaticTarget == target) programmaticTarget = null
                        }
                        if (latestSelected != target) {
                            onPageSelected(target)
                        }
                    }
                }
            }

            HorizontalPager(
                state = pagerState,
                userScrollEnabled = userScrollEnabled && !swipeGuard.isLocked,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                key = { page -> page },
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pagerState,
                    pagerSnapDistance = PagerSnapDistance.atMost(1)
                )
            ) { page ->
                Box(modifier = Modifier.fillMaxSize()) {
                    content(page)
                }
            }
        }
    }
}
