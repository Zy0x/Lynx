package com.noir.lynx.feature.system.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.LynxActionButton
import com.noir.lynx.designsystem.theme.AccentGreen
import com.noir.lynx.designsystem.theme.AccentOrange
import com.noir.lynx.designsystem.theme.BgSurfaceLowest
import com.noir.lynx.designsystem.theme.BorderSubtle
import com.noir.lynx.designsystem.theme.TextPrimary
import com.noir.lynx.designsystem.theme.TextSecondary
import com.noir.lynx.feature.system.data.SolKernelLiveTelemetry
import com.noir.lynx.feature.system.data.SolKernelTelemetryRepository
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Live Sol-Kernel telemetry card inside Tuning > System > Kernel.
 * Auto-hides on generic kernels that do not expose any supported section.
 */
@Composable
fun SolKernelTelemetryCard(
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val primaryAccent = MaterialTheme.colorScheme.primary
    var telemetry by remember { mutableStateOf(SolKernelLiveTelemetry(isLoading = true)) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isRecompressing by remember { mutableStateOf(false) }

    suspend fun reload() {
        isRefreshing = true
        telemetry = SolKernelTelemetryRepository.probe()
        isRefreshing = false
    }

    LaunchedEffect(Unit) {
        reload()
    }

    if (!telemetry.isLoading && !telemetry.hasAnySection) {
        return
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = primaryAccent.copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, primaryAccent.copy(alpha = 0.30f)),
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = primaryAccent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.sol_kernel_card_title),
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.sol_kernel_card_subtitle),
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = { scope.launch { reload() } },
                    enabled = !isRefreshing && !isRecompressing,
                    modifier = Modifier.size(48.dp),
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = primaryAccent,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.sol_kernel_refresh_cd),
                            tint = TextSecondary,
                        )
                    }
                }
            }

            if (telemetry.solGamePresent) {
                val activeLabel = if (telemetry.solGamePid > 0) {
                    val comm = telemetry.solGameComm.ifBlank { "PID ${telemetry.solGamePid}" }
                    stringResource(R.string.sol_kernel_game_active_val, comm, telemetry.solGamePid)
                } else {
                    stringResource(R.string.sol_kernel_game_standby)
                }
                SolKernelSectionBox(
                    title = stringResource(R.string.sol_kernel_sec_game_shield),
                    icon = Icons.Default.Shield,
                    badgeText = if (telemetry.reclaimShieldPresent) {
                        stringResource(R.string.sol_kernel_badge_shield_on)
                    } else {
                        stringResource(R.string.sol_kernel_badge_boost_only)
                    },
                    badgeColor = if (telemetry.reclaimShieldPresent) AccentGreen else primaryAccent,
                ) {
                    Text(
                        text = stringResource(
                            R.string.sol_kernel_game_metrics_line,
                            activeLabel,
                            telemetry.solGameBoost,
                        ),
                        color = TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            if (telemetry.touchPresent) {
                val healthy = telemetry.touchRecoveries == 0 &&
                    telemetry.touchStuckRel == 0 &&
                    telemetry.touchErrors == 0
                SolKernelSectionBox(
                    title = stringResource(R.string.sol_kernel_sec_touch_wdt),
                    icon = Icons.Default.TouchApp,
                    badgeText = stringResource(
                        if (healthy) R.string.sol_kernel_badge_healthy else R.string.sol_kernel_badge_warn,
                    ),
                    badgeColor = if (healthy) AccentGreen else AccentOrange,
                ) {
                    Text(
                        text = stringResource(
                            R.string.sol_kernel_touch_metrics_line,
                            telemetry.touchHzAvg.ifBlank { "-" },
                            telemetry.touchDtAvgUs,
                            telemetry.touchDtMaxUs,
                            telemetry.touchFwVer,
                        ),
                        color = TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = stringResource(
                            R.string.sol_kernel_touch_counters_line,
                            telemetry.touchRecoveries,
                            telemetry.touchStuckRel,
                            telemetry.touchErrors,
                        ),
                        color = if (healthy) TextSecondary else AccentOrange,
                        fontSize = 11.sp,
                    )
                }
            }

            if (telemetry.zramDualCompPresent) {
                val armed = telemetry.zramRecompAlgo != "none" && telemetry.zramRecompAlgo.isNotBlank()
                val ratioText = String.format(Locale.US, "%.2fx", telemetry.zramRatio)
                val primaryLabel = telemetry.zramPrimaryAlgo.ifBlank { "-" }.uppercase(Locale.US)
                val recompLabel = if (armed) telemetry.zramRecompAlgo.uppercase(Locale.US) else "NONE"
                SolKernelSectionBox(
                    title = stringResource(R.string.sol_kernel_sec_zram_dual),
                    icon = Icons.Default.Memory,
                    badgeText = "$primaryLabel → $recompLabel",
                    badgeColor = if (armed) AccentGreen else AccentOrange,
                ) {
                    Text(
                        text = stringResource(
                            R.string.sol_kernel_zram_metrics_line,
                            telemetry.zramOrigMb,
                            telemetry.zramComprMb,
                            ratioText,
                        ),
                        color = TextPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = stringResource(
                            R.string.sol_kernel_zram_pages_line,
                            telemetry.zramRecompPages,
                            telemetry.zramHugePages,
                        ),
                        color = TextSecondary,
                        fontSize = 11.sp,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LynxActionButton(
                        text = stringResource(R.string.sol_kernel_zram_recomp_btn),
                        icon = Icons.Default.Compress,
                        isLoading = isRecompressing,
                        accentColor = primaryAccent,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                isRecompressing = true
                                SolKernelTelemetryRepository.triggerZramRecompress()
                                telemetry = SolKernelTelemetryRepository.probe()
                                isRecompressing = false
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SolKernelSectionBox(
    title: String,
    icon: ImageVector,
    badgeText: String,
    badgeColor: Color,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = BgSurfaceLowest,
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = title,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = badgeColor.copy(alpha = 0.14f),
                    border = BorderStroke(0.7.dp, badgeColor.copy(alpha = 0.35f)),
                ) {
                    Text(
                        text = badgeText,
                        color = badgeColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                thickness = 0.6.dp,
            )
            content()
        }
    }
}
