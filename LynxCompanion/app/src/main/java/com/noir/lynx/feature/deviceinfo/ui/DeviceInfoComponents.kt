package com.noir.lynx.feature.deviceinfo.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizeUiText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.designsystem.controls.LynxCompactSearchBar
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.deviceinfo.model.DetailSheetItem
import com.noir.lynx.feature.deviceinfo.model.DetailSheetPayload
import java.util.Locale

enum class M3GroupPosition { SINGLE, FIRST, MIDDLE, LAST }

enum class StatusTone { SAFE, WARN, DANGER, NEUTRAL }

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

fun positionForIndex(index: Int, total: Int): M3GroupPosition = when {
    total <= 1 -> M3GroupPosition.SINGLE
    index == 0 -> M3GroupPosition.FIRST
    index == total - 1 -> M3GroupPosition.LAST
    else -> M3GroupPosition.MIDDLE
}

/**
 * Tokenized keyword matcher: every whitespace-separated keyword must appear in at least
 * one of the supplied fields (order-independent).
 */
internal fun matchesQueryTokens(query: String, vararg fields: String): Boolean {
    val tokens = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotBlank() }
    if (tokens.isEmpty()) return true
    val combined = fields.joinToString(" ") { it.lowercase(Locale.ROOT) }
    return tokens.all { combined.contains(it) }
}

internal val SENSITIVE_LABEL_REGEX = Regex(
    """(^|[._\-\s])(serialno|serial|imei\d*|imsi\d*|iccid\d*|msisdn|nomor telepon|android[_\s]?id|ssaid|gsf[_\s]?id|bssid|ssid|mac|wifi[_\s]?mac|bt[_\s]?mac|bluetooth[_\s]?mac|uuid|keybox|auth[_\s]?token|private[_\s]?key|attest[_\s]?key|em\.did|chip[_\s]?id|die[_\s]?id|widevine.*id|ip publik|wan)($|[._\-\s=:])""",
    RegexOption.IGNORE_CASE
)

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
fun M3StatusBadge(
    text: String,
    tone: StatusTone,
    modifier: Modifier = Modifier
) {
    val semantic = LocalLynxSemanticColors.current
    val bg = when (tone) {
        StatusTone.SAFE -> semantic.safeContainer
        StatusTone.WARN -> semantic.warnContainer
        StatusTone.DANGER -> semantic.dangerContainer
        StatusTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = when (tone) {
        StatusTone.SAFE -> semantic.onSafeContainer
        StatusTone.WARN -> semantic.onWarnContainer
        StatusTone.DANGER -> semantic.onDangerContainer
        StatusTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = fg,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .background(bg, CircleShape)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

@Composable
fun M3SectionHeader(
    title: String,
    badge: String? = null,
    hint: String? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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
        if (!hint.isNullOrBlank()) {
            Text(
                text = hint,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Atomic Material 3 Expressive Spec Row (1 Metric = 1 Clean Row, Zero Truncation).
 * - Copy to clipboard is strictly HOLD (long-press) to prevent accidental copies while scrolling/tapping.
 * - Non-interactive rows omit tap ripple so users clearly see which rows can be tapped.
 * - Sensitive fields are masked/blurred by default; tap once to reveal, tap again to hide.
 */
val LocalPrivacyUnlockRequester = staticCompositionLocalOf<(() -> Unit)?> { null }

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
    badgeText: String? = null,
    badgeTone: StatusTone = StatusTone.NEUTRAL,
    hint: String? = null,
    onCopied: (String) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val unlockRequester = LocalPrivacyUnlockRequester.current
    val safeVal = value.ifBlank { "—" }
    val isSensitiveValue = sensitive && safeVal != "—"
    var revealed by remember(label, globalPrivacyShield) { mutableStateOf(false) }
    val isMasked = isSensitiveValue && (globalPrivacyShield || !revealed)
    val displayVal = if (isMasked) "••••••••••••" else safeVal
    val badgeExtra = if (!badgeText.isNullOrBlank()) badgeText.length + 14 else 0
    val sensExtra = if (isSensitiveValue) 4 else 0
    val monoFactor = if (mono || isMasked) 1.2f else 1.0f
    val valCost = displayVal.length * monoFactor + badgeExtra + sensExtra
    val stacked = forceStacked || displayVal.contains('\n') || valCost > 32f || (label.length + valCost) > 46f

    val shape = m3RowShape(position)
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 1.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer, shape)
            .semantics {
                if (isMasked) contentDescription = "$label, ${localizeUiText(context, "disembunyikan")}"
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = if (isSensitiveValue) LocalIndication.current else null,
                onClickLabel = if (isSensitiveValue) localizeUiText(context, if (isMasked) "Tampilkan" else "Sembunyikan") else null,
                onLongClickLabel = localizeUiText(context, "Salin"),
                onClick = {
                    if (isSensitiveValue) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (globalPrivacyShield) {
                            if (unlockRequester != null) {
                                unlockRequester()
                            } else {
                                onCopied(localizeUiText(context, "Nonaktifkan Kunci Privasi (ikon perisai) untuk melihat"))
                            }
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
                        copyToClipboard(context, label, safeVal, onCopied, sensitive = isSensitiveValue)
                    }
                }
            )
    ) {
        if (!stacked) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = label,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f, fill = false).padding(end = 10.dp)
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
                            textAlign = TextAlign.End
                        )
                        if (!badgeText.isNullOrBlank()) {
                            M3StatusBadge(text = badgeText, tone = badgeTone)
                        }
                        if (isSensitiveValue) {
                            Icon(
                                imageVector = if (isMasked) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = localizeUiText(context, if (isMasked) "Tampilkan" else "Sembunyikan"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                if (!hint.isNullOrBlank()) {
                    Text(
                        text = hint,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!badgeText.isNullOrBlank()) {
                            M3StatusBadge(text = badgeText, tone = badgeTone)
                        }
                        if (isSensitiveValue) {
                            Icon(
                                imageVector = if (isMasked) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = localizeUiText(context, if (isMasked) "Tampilkan" else "Sembunyikan"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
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
                    softWrap = true
                )
                if (!hint.isNullOrBlank()) {
                    Text(
                        text = hint,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                    )
                }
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
    enabled: Boolean = true,
    badgeText: String? = null,
    badgeTone: StatusTone = StatusTone.NEUTRAL,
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
            .then(
                if (enabled) {
                    Modifier.clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                } else {
                    Modifier
                }
            )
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
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!badgeText.isNullOrBlank()) {
                        M3StatusBadge(text = badgeText, tone = badgeTone)
                    }
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.72f),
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
                        color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    )
                }
                if (enabled) {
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
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun M3DetailBottomSheet(
    payload: DetailSheetPayload,
    onDismiss: () -> Unit,
    onCopied: (String) -> Unit,
    globalPrivacyShield: Boolean = true,
    onRequestUnlock: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val unlockRequester = onRequestUnlock ?: LocalPrivacyUnlockRequester.current
    var query by remember(payload) { mutableStateOf("") }
    val filtered = remember(payload, query) {
        if (query.isBlank()) payload.items
        else payload.items.filter { matchesQueryTokens(query, it.label, it.value, it.tag) }
    }
    val semantic = LocalLynxSemanticColors.current
    val isDark = LocalLynxThemeDark.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .navigationBarsPadding()
                .imePadding()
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
                    if (payload.items.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Tahan baris untuk menyalin",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                        )
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Tutup")
                }
            }

            if (payload.searchable && payload.items.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                LynxCompactSearchBar(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = com.noir.lynx.core.locale.localizedUiText("Cari di dalam daftar..."),
                    clearContentDescription = com.noir.lynx.core.locale.localizedUiText("Bersihkan"),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }

            Spacer(Modifier.height(12.dp))

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (payload.items.isEmpty()) {
                            "Data tidak tersedia atau tidak diekspos oleh sistem perangkat ini."
                        } else {
                            "Tidak ada data yang cocok."
                        },
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(
                        items = filtered,
                        key = { idx, item -> "${idx}_${item.label}_${item.tag}_${item.value.hashCode()}" }
                    ) { idx, item ->
                        val rowShape = m3RowShape(positionForIndex(idx, filtered.size))
                        val sheetHaptic = LocalHapticFeedback.current
                        val rowInteraction = remember { MutableInteractionSource() }
                        val tagColor = when (item.tag.uppercase(Locale.ROOT)) {
                            "PANAS", "DANGER", "KRITIS", "TIDAK DIIZINKAN" -> MaterialTheme.colorScheme.error
                            "WASPADA", "WARN", "SEDANG" -> if (isDark) semantic.warn else semantic.onWarnContainer
                            "AMAN", "NORMAL", "DIIZINKAN", "OK" -> if (isDark) semantic.safe else semantic.onSafeContainer
                            else -> MaterialTheme.colorScheme.primary
                        }
                        val isItemSensitive = item.sensitive || SENSITIVE_LABEL_REGEX.containsMatchIn(item.label)
                        val isItemMasked = isItemSensitive && globalPrivacyShield && item.value.isNotBlank()
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(rowShape)
                                .background(MaterialTheme.colorScheme.surfaceContainer, rowShape)
                                .combinedClickable(
                                    interactionSource = rowInteraction,
                                    indication = if (isItemMasked) LocalIndication.current else null,
                                    onClick = {
                                        if (isItemMasked) {
                                            sheetHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (unlockRequester != null) {
                                                unlockRequester()
                                            } else {
                                                onCopied(localizeUiText(context, "Verifikasi kunci layar untuk melihat data sensitif"))
                                            }
                                        }
                                    },
                                    onLongClick = {
                                        sheetHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (isItemMasked) {
                                            onCopied(localizeUiText(context, "Buka Kunci Privasi dulu sebelum menyalin data sensitif"))
                                        } else {
                                            copyToClipboard(
                                                context = context,
                                                label = item.label,
                                                value = item.value.ifBlank { item.label },
                                                onCopied = onCopied,
                                                sensitive = isItemSensitive
                                            )
                                        }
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
                                            text = if (isItemSensitive && globalPrivacyShield) localizeUiText(context, "Terkunci") else item.tag,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tagColor
                                        )
                                    }
                                }
                                if (item.value.isNotBlank()) {
                                    Text(
                                        text = if (isItemMasked) "••••••••••••" else item.value,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        fontFamily = if (item.mono || isItemMasked) FontFamily.Monospace else FontFamily.Default,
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
