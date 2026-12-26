package com.noir.lynx.feature.deviceinfo.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizeUiText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.feature.deviceinfo.model.DetailSheetItem
import com.noir.lynx.feature.deviceinfo.model.DetailSheetPayload

enum class M3GroupPosition { SINGLE, FIRST, MIDDLE, LAST }

private val SHAPE_SINGLE = RoundedCornerShape(20.dp)
private val SHAPE_FIRST = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
private val SHAPE_MIDDLE = RoundedCornerShape(6.dp)
private val SHAPE_LAST = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)

fun m3RowShape(pos: M3GroupPosition): Shape = when (pos) {
    M3GroupPosition.SINGLE -> SHAPE_SINGLE
    M3GroupPosition.FIRST -> SHAPE_FIRST
    M3GroupPosition.MIDDLE -> SHAPE_MIDDLE
    M3GroupPosition.LAST -> SHAPE_LAST
}

private const val MAX_CLIPBOARD_BYTES = 512 * 1024

fun copyToClipboard(
    context: Context,
    label: String,
    value: String,
    onCopied: (String) -> Unit,
    sensitive: Boolean = false
): Boolean {
    val byteSize = value.toByteArray(Charsets.UTF_8).size
    if (byteSize > MAX_CLIPBOARD_BYTES) {
        onCopied(localizeUiText(context, "Laporan terlalu besar untuk clipboard (${byteSize / 1024} KB). Gunakan Bagikan File atau Simpan."))
        return false
    }
    return try {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = ClipData.newPlainText(label, value).apply {
            if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
        }
        cm?.setPrimaryClip(clip)
        onCopied(localizeUiText(context, "Disalin: $label"))
        true
    } catch (e: Exception) {
        onCopied(localizeUiText(context, "Gagal menyalin ke clipboard (data terlalu besar atau ditolak sistem). Gunakan Bagikan File atau Simpan."))
        false
    }
}

@Composable
fun M3SectionHeader(
    title: String,
    badge: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            letterSpacing = 0.2.sp,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (!badge.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = badge,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

/**
 * Atomic Material 3 Expressive Spec Row (1 Metric = 1 Clean Row, Zero Truncation).
 * - Copy to clipboard is strictly HOLD (long-press) to prevent accidental copies while scrolling/tapping.
 * - Sensitive fields are masked/blurred by default; tap once to reveal, tap again to hide.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun M3AtomicSpecRow(
    label: String,
    value: String,
    position: M3GroupPosition,
    mono: Boolean = false,
    isDanger: Boolean = false,
    forceStacked: Boolean = false,
    sensitive: Boolean = false,
    globalPrivacyShield: Boolean = false,
    onCopied: (String) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val safeVal = value.ifBlank { "—" }
    val isSensitiveValue = sensitive && safeVal != "—"
    var revealed by remember(label, globalPrivacyShield) { mutableStateOf(false) }
    val isMasked = isSensitiveValue && (globalPrivacyShield || !revealed)
    val displayVal = if (isMasked) "••••••••••••" else safeVal
    val stacked = forceStacked || displayVal.length > 24 || (label.length + displayVal.length) > 40 || displayVal.contains('\n')

    val shape = m3RowShape(position)
    val valueModifier = if (isMasked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(5.dp)
    } else Modifier

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 1.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer, shape)
            .combinedClickable(
                onClick = {
                    if (isSensitiveValue) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (globalPrivacyShield) {
                            onCopied(localizeUiText(context, "Nonaktifkan Privacy Shield (ikon perisai) untuk melihat"))
                        } else {
                            revealed = !revealed
                        }
                    }
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (isMasked) {
                        onCopied(localizeUiText(context, "Ketuk dulu untuk membuka data sebelum menyalin"))
                    } else {
                        copyToClipboard(context, label, safeVal, onCopied)
                    }
                }
            )
    ) {
        if (!stacked) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = label,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 12.dp)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = displayVal,
                        fontSize = if (mono) 12.5.sp else 14.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = if (mono || isMasked) FontFamily.Monospace else FontFamily.Default,
                        color = when {
                            isMasked -> MaterialTheme.colorScheme.onSurfaceVariant
                            safeVal == "—" -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.52f)
                            isDanger -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        textAlign = TextAlign.End,
                        modifier = valueModifier
                    )
                    if (isSensitiveValue) {
                        Icon(
                            imageVector = if (isMasked) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (isMasked) "Tampilkan" else "Sembunyikan",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isSensitiveValue) {
                        Icon(
                            imageVector = if (isMasked) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (isMasked) "Tampilkan" else "Sembunyikan",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Text(
                    text = displayVal,
                    fontSize = if (mono) 12.5.sp else 14.sp,
                    lineHeight = if (mono) 18.sp else 20.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = if (mono || isMasked) FontFamily.Monospace else FontFamily.Default,
                    color = when {
                        isMasked -> MaterialTheme.colorScheme.onSurfaceVariant
                        safeVal == "—" -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.52f)
                        isDanger -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    softWrap = true,
                    modifier = valueModifier
                )
            }
        }
    }
}

/**
 * Non-breaking Material 3 Tonal Chip Group Row (prevents mid-word line breaks like "DCI-\nP3").
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun M3ChipGroupRow(
    label: String,
    chips: List<String>,
    position: M3GroupPosition,
    accent: Boolean = false
) {
    if (chips.isEmpty()) return
    val shape = m3RowShape(position)
    val chipBg = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val chipFg = if (accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 1.dp)
            .background(MaterialTheme.colorScheme.surfaceContainer, shape)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                chips.forEach { chip ->
                    Text(
                        text = chip,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = chipFg,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .background(chipBg, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun M3DrillDownRow(
    title: String,
    subtitle: String,
    trailingText: String,
    position: M3GroupPosition,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val shape = m3RowShape(position)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 1.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer, shape)
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        softWrap = true
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (trailingText.isNotBlank()) {
                    Text(
                        text = trailingText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun M3BentoQuickTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    shape: Shape,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                softWrap = true
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun M3DetailBottomSheet(
    payload: DetailSheetPayload,
    onDismiss: () -> Unit,
    onCopied: (String) -> Unit
) {
    val context = LocalContext.current
    var query by remember(payload) { mutableStateOf("") }
    val filtered = remember(payload, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) payload.items
        else payload.items.filter {
            it.label.lowercase().contains(q) || it.value.lowercase().contains(q) || it.tag.lowercase().contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = payload.title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (payload.subtitle.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = payload.subtitle,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            softWrap = true
                        )
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Tutup")
                }
            }

            if (payload.searchable) {
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Cari di dalam daftar...", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, contentDescription = com.noir.lynx.core.locale.localizedUiText("Hapus"), modifier = Modifier.size(18.dp))
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = CircleShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(12.dp))

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Tidak ada data yang cocok.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(filtered) { idx, item ->
                        val pos = when {
                            filtered.size == 1 -> M3GroupPosition.SINGLE
                            idx == 0 -> M3GroupPosition.FIRST
                            idx == filtered.lastIndex -> M3GroupPosition.LAST
                            else -> M3GroupPosition.MIDDLE
                        }
                        val rowShape = m3RowShape(pos)
                        val sheetHaptic = LocalHapticFeedback.current
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(rowShape)
                                .background(MaterialTheme.colorScheme.surfaceContainer, rowShape)
                                .combinedClickable(
                                    onClick = {},
                                    onLongClick = {
                                        sheetHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        copyToClipboard(context, item.label, item.value.ifBlank { item.label }, onCopied)
                                    }
                                )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = item.label,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        fontFamily = if (item.mono && item.value.isBlank()) FontFamily.Monospace else FontFamily.Default,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        softWrap = true,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                    if (item.tag.isNotBlank()) {
                                        Text(
                                            text = item.tag,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                if (item.value.isNotBlank()) {
                                    Text(
                                        text = item.value,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        fontFamily = if (item.mono) FontFamily.Monospace else FontFamily.Default,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        softWrap = true
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
