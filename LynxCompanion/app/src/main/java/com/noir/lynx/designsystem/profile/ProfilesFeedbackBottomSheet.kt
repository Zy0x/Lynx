package com.noir.lynx.designsystem.profile

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.setModeFeedbackDualMorph
import com.noir.lynx.ui.setModeFeedbackStyle

/**
 * ProfilesFeedbackBottomSheet — Material Design 3 ModalBottomSheet for Notification & Feedback Style Selection.
 */
@Composable
fun ProfilesFeedbackBottomSheet(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    context: Context,
    onDismiss: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary

    LynxModalBottomSheet(
        title = "Gaya Notifikasi & Umpan Balik",
        subtitle = "Pilih indikator visual saat profil performa beralih",
        onDismiss = onDismiss
    ) {
        val feedbackOptions = listOf(
            Triple("jewel_top", "Kapsul Melayang (Atas)", "Indikator dinamis melayang di bagian atas layar"),
            Triple("jewel_bottom", "Kapsul Melayang (Bawah)", "Indikator dinamis melayang di bagian bawah layar"),
            Triple("system_toast", "Toast Standar Android", "Notifikasi teks bawaan sistem operasi"),
            Triple("status_bar", "Status Bar Saja", "Pemberitahuan senyap di bilah status tanpa overlay pop-up"),
            Triple("disabled", "Nonaktifkan Feedback", "Hening total — tanpa notifikasi atau pop-up visual")
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            feedbackOptions.forEach { (key, title, subtitle) ->
                val isSelected = uiState.modeFeedbackStyle == key
                Surface(
                    onClick = {
                        viewModel.setModeFeedbackStyle(context, key)
                        when (key) {
                            "jewel_top", "jewel_bottom" -> {
                                viewModel.triggerModeFeedback("balance", "Seimbang", 0xFF00A3FFL)
                            }
                            "system_toast" -> {
                                viewModel.dismissModeFeedback()
                                android.widget.Toast.makeText(
                                    context,
                                    com.noir.lynx.core.locale.localizeUiText(context, "Lynx: Mode Seimbang"),
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                            "status_bar" -> {
                                viewModel.dismissModeFeedback()
                                viewModel.triggerUniversalToast(
                                    "Status Bar Saja (Hening)",
                                    statusTag = "HENING",
                                    type = com.noir.lynx.data.ToastType.INFO,
                                    accentColorHex = 0xFF00E5FF,
                                    durationMs = 1500L
                                )
                            }
                            "disabled" -> {
                                viewModel.dismissModeFeedback()
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) accent.copy(alpha = 0.12f) else BgElevated,
                    border = BorderStroke(
                        if (isSelected) 0.9.dp else 0.6.dp,
                        if (isSelected) accent.copy(alpha = 0.42f) else BorderSubtle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = title,
                                    color = if (isSelected) accent else TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                )
                                if (key == "jewel_top") {
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = BgSurfaceLowest,
                                        border = BorderStroke(0.5.dp, BorderSubtle)
                                    ) {
                                        Text(
                                            text = "DEFAULT",
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = subtitle,
                                color = TextSecondary,
                                fontSize = 11.5.sp,
                                lineHeight = 15.5.sp
                            )
                        }

                        RadioButton(
                            selected = isSelected,
                            onClick = null,
                            colors = RadioButtonDefaults.colors(
                                selectedColor = accent,
                                unselectedColor = TextSecondary
                            )
                        )
                    }
                }
            }
        }

        HorizontalDivider(
            color = BorderSubtle,
            thickness = 0.8.dp,
            modifier = Modifier.padding(vertical = 14.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = "Sinkronisasi Morpher Header",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Teks header ikut bertransisi serasi saat notifikasi aktif",
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 15.5.sp
                )
            }
            Switch(
                checked = uiState.modeFeedbackDualMorph,
                onCheckedChange = { viewModel.setModeFeedbackDualMorph(context, it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = BgDeepOled,
                    checkedTrackColor = accent,
                    uncheckedThumbColor = TextSecondary,
                    uncheckedTrackColor = BgElevated,
                    uncheckedBorderColor = BorderSubtle
                )
            )
        }

        Spacer(Modifier.height(14.dp))

        Button(
            onClick = {
                val sampleModes = listOf(
                    Triple("powersave", "Hemat", 0xFF00E676L),
                    Triple("balance", "Seimbang", 0xFF00A3FFL),
                    Triple("performance", "Performa", 0xFFFF9100L),
                    Triple("extreme", "Ekstrem", 0xFFFF3D00L)
                )
                val randomSample = sampleModes.random()

                when (uiState.modeFeedbackStyle) {
                    "jewel_top", "jewel_bottom" -> {
                        viewModel.triggerModeFeedback(randomSample.first, randomSample.second, randomSample.third)
                    }
                    "system_toast" -> {
                        android.widget.Toast.makeText(
                            context,
                            com.noir.lynx.core.locale.localizeUiText(context, "Lynx: Mode ${randomSample.second}"),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                    "status_bar" -> {
                        viewModel.triggerUniversalToast(
                            "Status Bar Saja (Hening)",
                            statusTag = "HENING",
                            type = com.noir.lynx.data.ToastType.INFO,
                            accentColorHex = 0xFF00E5FF,
                            durationMs = 1500L
                        )
                    }
                    "disabled" -> {
                        viewModel.triggerUniversalToast(
                            "Feedback Dinonaktifkan (Hening Total)",
                            statusTag = "OFF",
                            type = com.noir.lynx.data.ToastType.INFO,
                            accentColorHex = 0xFF888888,
                            durationMs = 1500L
                        )
                    }
                }
            },
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accent.copy(alpha = 0.12f),
                contentColor = accent
            ),
            border = BorderStroke(0.8.dp, accent.copy(alpha = 0.40f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Uji Coba Animasi Toast (Live Test)",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
