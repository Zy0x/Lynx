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

@Composable
fun GovernorPickerBottomSheet(
    cluster: CpuClusterInfo,
    onDismiss: () -> Unit,
    onGovChange: (policyId: Int, gov: String) -> Unit
) {
    val primaryAccent = MaterialTheme.colorScheme.primary
    val clusterAccent = primaryAccent

    LynxModalBottomSheet(
        title = stringResource(R.string.cpu_cluster_pick_gov),
        subtitle = "${stringResource(R.string.cpu_cluster_gov_subtitle, cluster.id, cluster.role)} • ${cluster.curGov}",
        onDismiss = onDismiss,
        scrollableBody = true
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            cluster.availGovs.forEach { gov ->
                val isSelected = gov == cluster.curGov
                val (tag, desc) = when (gov.lowercase()) {
                    "schedutil" -> Pair(
                        stringResource(R.string.cpu_gov_tag_recommended),
                        stringResource(R.string.cpu_gov_schedutil_desc)
                    )
                    "performance" -> Pair(
                        stringResource(R.string.cpu_gov_tag_max_perf),
                        stringResource(R.string.cpu_gov_performance_desc)
                    )
                    "powersave" -> Pair(
                        stringResource(R.string.cpu_gov_tag_extreme_saver),
                        stringResource(R.string.cpu_gov_powersave_desc)
                    )
                    "ondemand" -> Pair(
                        stringResource(R.string.cpu_gov_tag_traditional),
                        stringResource(R.string.cpu_gov_ondemand_desc)
                    )
                    "conservative" -> Pair(
                        stringResource(R.string.cpu_gov_tag_gradual),
                        stringResource(R.string.cpu_gov_conservative_desc)
                    )
                    "userspace" -> Pair(
                        stringResource(R.string.cpu_gov_tag_manual),
                        stringResource(R.string.cpu_gov_userspace_desc)
                    )
                    else -> Pair(
                        stringResource(R.string.cpu_gov_tag_alternative),
                        stringResource(R.string.cpu_gov_other_desc)
                    )
                }

                Surface(
                    onClick = {
                        onGovChange(cluster.id, gov)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) clusterAccent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(0.9.dp, if (isSelected) clusterAccent.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = gov,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) clusterAccent else TextPrimary
                                )
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Text(
                                        text = tag,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextSecondary,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = desc,
                                fontSize = 11.5.sp,
                                color = TextSecondary,
                                lineHeight = 15.5.sp
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = clusterAccent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
