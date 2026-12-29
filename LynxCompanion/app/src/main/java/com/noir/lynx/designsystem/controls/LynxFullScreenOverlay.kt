package com.noir.lynx.designsystem.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark

/**
 * Full-screen Material 3 overlay Dialog for dense, multi-control or scrolling workflows
 * (Cache cleaner, ART manager, Codec catalog, App picker, Diagnostic export, Logcat saver,
 * Crash/Log detail, Session reports).
 *
 * Uses a native `Dialog` so Android back button and touch gestures stay completely isolated
 * from underlying `HorizontalPager`s and bottom navigation.
 */
@Composable
fun LynxFullScreenOverlay(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    showBackArrow: Boolean = false,
    scrollableBody: Boolean = false,
    showHeaderDivider: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val bgColor = if (isDark) cs.background else cs.surfaceContainerHigh
    val headerBg = if (isDark) cs.surfaceContainerLow else cs.surface

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = bgColor
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgColor)
            ) {
                Surface(
                    color = headerBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showBackArrow) {
                                IconButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = localizedUiText("Kembali"),
                                        tint = cs.onSurface
                                    )
                                }
                            } else {
                                Spacer(Modifier.width(12.dp))
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    color = cs.onSurface,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!subtitle.isNullOrBlank()) {
                                    Text(
                                        text = subtitle,
                                        color = cs.onSurfaceVariant,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                content = actions
                            )

                            if (!showBackArrow) {
                                IconButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = localizedUiText("Tutup"),
                                        tint = cs.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        if (showHeaderDivider) {
                            HorizontalDivider(
                                color = cs.outlineVariant.copy(alpha = 0.45f),
                                thickness = 0.6.dp
                            )
                        }
                    }
                }

                val bodyMod = if (scrollableBody) {
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .let { if (bottomBar == null) it.navigationBarsPadding().imePadding() else it }
                } else {
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .let { if (bottomBar == null) it.navigationBarsPadding().imePadding() else it }
                }

                Column(
                    modifier = bodyMod,
                    content = content
                )

                if (bottomBar != null) {
                    Surface(
                        color = headerBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .imePadding()
                        ) {
                            HorizontalDivider(
                                color = cs.outlineVariant.copy(alpha = 0.45f),
                                thickness = 0.6.dp
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                bottomBar()
                            }
                        }
                    }
                }
            }
        }
    }
}
