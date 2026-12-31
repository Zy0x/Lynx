package com.noir.lynx.feature.cpu.ui.cluster.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.R
import com.noir.lynx.data.CpuClusterInfo
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.theme.*
import java.util.Locale

@Composable
fun FrequencyPickerBottomSheet(
    cluster: CpuClusterInfo,
    isMinPicker: Boolean,
    onDismiss: () -> Unit,
    onFreqChange: (policyId: Int, minFreq: Long?, maxFreq: Long?) -> Unit
) {
    val primaryAccent = MaterialTheme.colorScheme.primary
    val clusterAccent = primaryAccent
    val freqs = cluster.availFreqs.sorted()
    val curFreq = if (isMinPicker) cluster.curMin else cluster.curMax

    LynxModalBottomSheet(
        title = if (isMinPicker) {
            stringResource(R.string.cpu_cluster_pick_min_limit)
        } else {
            stringResource(R.string.cpu_cluster_pick_max_limit)
        },
        subtitle = "${stringResource(R.string.cpu_cluster_policy_subtitle, cluster.id, cluster.role, cluster.cpus)} • ${curFreq / 1000} MHz",
        onDismiss = onDismiss,
        scrollableBody = true
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            freqs.chunked(2).forEach { rowFreqs ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowFreqs.forEach { f ->
                        val mhz = (f / 1000).toInt()
                        val isSelected = f == curFreq || (curFreq > 0 && f / 1000 == curFreq / 1000)
                        val isAutoAdjust = if (isMinPicker) f > cluster.curMax else f < cluster.curMin

                        Surface(
                            onClick = {
                                if (isMinPicker) {
                                    val newMax = if (f > cluster.curMax) f else cluster.curMax
                                    onFreqChange(cluster.id, f, newMax)
                                } else {
                                    val newMin = if (f < cluster.curMin) f else cluster.curMin
                                    onFreqChange(cluster.id, newMin, f)
                                }
                                onDismiss()
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = when {
                                isSelected -> clusterAccent.copy(alpha = 0.14f)
                                isAutoAdjust -> SemanticWarn.copy(alpha = 0.12f)
                                else -> MaterialTheme.colorScheme.surfaceContainerLowest
                            },
                            border = BorderStroke(
                                0.9.dp,
                                when {
                                    isSelected -> clusterAccent.copy(alpha = 0.45f)
                                    isAutoAdjust -> SemanticWarn.copy(alpha = 0.38f)
                                    else -> MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = if (mhz >= 1000) {
                                            String.format(Locale.US, "%.2f GHz", mhz / 1000f)
                                        } else {
                                            "$mhz MHz"
                                        },
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = when {
                                            isSelected -> clusterAccent
                                            isAutoAdjust -> SemanticWarn
                                            else -> TextPrimary
                                        }
                                    )
                                    Text(
                                        text = "$mhz MHz",
                                        fontSize = 11.sp,
                                        color = if (isAutoAdjust) SemanticWarn.copy(alpha = 0.85f) else TextSecondary
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = clusterAccent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else if (isAutoAdjust) {
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = SemanticWarn.copy(alpha = 0.2f)
                                    ) {
                                        Text(
                                            text = if (isMinPicker) {
                                                stringResource(R.string.cpu_cluster_auto_max)
                                            } else {
                                                stringResource(R.string.cpu_cluster_auto_min)
                                            },
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = SemanticWarn,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (rowFreqs.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
