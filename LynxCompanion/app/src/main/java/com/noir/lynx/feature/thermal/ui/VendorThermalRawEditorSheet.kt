package com.noir.lynx.feature.thermal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.hardware.VendorThermalConfigManager
import kotlinx.coroutines.launch

/**
 * VendorThermalRawEditorSheet — Modal Bottom Sheet for Power Users.
 * Uses [LynxModalBottomSheet] for unified MD3 surface, sticky header with weight(1f) + 48dp Close button,
 * vertical scrolling, IME/navigation bar insets, and >= 48dp action buttons.
 */
@Composable
fun VendorThermalRawEditorSheet(
    initialContent: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val primaryAccent = MaterialTheme.colorScheme.primary
    var textValue by remember { mutableStateOf(initialContent) }
    var isSaving by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }

    LynxModalBottomSheet(
        title = "Editor Raw INI Konfigurasi Vendor",
        subtitle = "Sunting langsung berkas konfigurasi termal OEM.",
        onDismiss = onDismiss,
        scrollableBody = true
    ) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (feedbackMessage != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = primaryAccent.copy(alpha = 0.12f),
                    border = BorderStroke(0.8.dp, primaryAccent.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = feedbackMessage.orEmpty(),
                        color = primaryAccent,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Monospace Editor Field
            OutlinedTextField(
                value = textValue,
                onValueChange = { textValue = it },
                textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    color = TextPrimary,
                    lineHeight = 16.sp
                ),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = BgSurfaceLowest,
                    unfocusedContainerColor = BgSurfaceLowest,
                    focusedBorderColor = primaryAccent,
                    unfocusedBorderColor = BorderSubtle,
                    cursorColor = primaryAccent
                ),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = 320.dp)
            )

            // Bottom Action Row (>= 48.dp touch targets)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Batal",
                        color = TextSecondary,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = {
                        isSaving = true
                        coroutineScope.launch {
                            val res = VendorThermalConfigManager.applyRawContent(textValue, isLive = true)
                            if (res.isSuccess) {
                                feedbackMessage = "Perubahan berhasil diterapkan secara Live Bind Mount!"
                                kotlinx.coroutines.delay(800)
                                onDismiss()
                            } else {
                                feedbackMessage = "Gagal menerapkan: ${res.exceptionOrNull()?.message}"
                            }
                            isSaving = false
                        }
                    },
                    enabled = !isSaving,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primaryAccent,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Save,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isSaving) "Menerapkan..." else "Terapkan Live",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
