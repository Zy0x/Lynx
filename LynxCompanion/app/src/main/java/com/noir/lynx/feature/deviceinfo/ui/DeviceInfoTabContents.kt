package com.noir.lynx.feature.deviceinfo.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.feature.deviceinfo.model.*
import java.text.NumberFormat
import java.util.Locale

private val PERSONAL_KEY_REGEX = Regex(
    """(^|[._\-\s])(serialno|serial|imei\d*|imsi\d*|iccid\d*|msisdn|android_id|ssaid|gsf_id|bssid|ssid|mac|wifi_mac|bt_mac|uuid|keybox|auth_token|private_key|attest_key|em\.did|chipid|chip_id)($|[._\-\s=:])""",
    RegexOption.IGNORE_CASE
)
private val FORENSIC_PERSONAL_REGEX = Regex(
    """(serial|imei|imsi|iccid|keybox|diblokir)""",
    RegexOption.IGNORE_CASE
)
private val FORENSIC_SHIELD_EXTRA_REGEX = Regex(
    """(sha-256|verified boot key|root ca|ekosistem root|modul)""",
    RegexOption.IGNORE_CASE
)
private val PERSONAL_DIGIT_RUN_REGEX = Regex("""\b\d{14,22}\b""")
private val TCP_PART_REGEX = Regex("""(TCP[^·|;,]*)""", RegexOption.IGNORE_CASE)
private val NUMBER_TOKEN_REGEX = Regex("""\b\d{4,}\b""")

internal data class SpecEntry(
    val label: String,
    val value: String,
    val mono: Boolean = false,
    val isDanger: Boolean = false,
    val sensitive: Boolean = false,
    val badgeText: String? = null,
    val badgeTone: StatusTone = StatusTone.NEUTRAL,
    val hint: String? = null,
    val forceStacked: Boolean = false
)

internal data class DrillItemSpec(
    val key: String,
    val title: String,
    val subtitle: String,
    val trailingText: String,
    val enabled: Boolean = true,
    val badgeText: String? = null,
    val badgeTone: StatusTone = StatusTone.NEUTRAL,
    val searchKeywords: String = "",
    val onClick: () -> Unit
)

internal data class ChipGroupSpec(
    val key: String,
    val label: String,
    val chips: List<String>,
    val accent: Boolean = false,
    val searchKeywords: String = ""
)

internal fun LazyListScope.renderSpecGroup(
    keyPrefix: String,
    sectionTitle: String,
    entries: List<SpecEntry>,
    query: String,
    privacyShield: Boolean,
    onCopied: (String) -> Unit,
    sectionBadge: String? = null,
    sectionHint: String? = null
): Boolean {
    val filtered = entries.filter { e ->
        e.value.isNotBlank() && matchesQueryTokens(query, e.label, e.value, e.hint.orEmpty(), e.badgeText.orEmpty())
    }
    if (filtered.isEmpty()) return false

    if (sectionTitle.isNotBlank()) {
        item(key = "${keyPrefix}_hdr") {
            M3SectionHeader(sectionTitle, badge = sectionBadge, hint = sectionHint)
        }
    } else {
        item(key = "${keyPrefix}_spacer") { Spacer(Modifier.height(4.dp)) }
    }
    items(filtered.size, key = { i -> "${keyPrefix}_row_$i" }) { i ->
        val e = filtered[i]
        M3AtomicSpecRow(
            label = e.label,
            value = e.value,
            position = positionForIndex(i, filtered.size),
            mono = e.mono,
            isDanger = e.isDanger,
            forceStacked = e.forceStacked,
            sensitive = e.sensitive,
            globalPrivacyShield = privacyShield,
            badgeText = e.badgeText,
            badgeTone = e.badgeTone,
            hint = e.hint,
            onCopied = onCopied
        )
    }
    return true
}

internal fun LazyListScope.renderDrillGroup(
    keyPrefix: String,
    sectionTitle: String,
    itemsList: List<DrillItemSpec>,
    query: String,
    sectionBadge: String? = null,
    sectionHint: String? = null,
    collapseUnavailable: Boolean = true
): Boolean {
    val visible = itemsList.filter { item ->
        matchesQueryTokens(query, item.title, item.subtitle, item.trailingText, item.searchKeywords, item.badgeText.orEmpty())
    }
    if (visible.isEmpty()) return false

    if (sectionTitle.isNotBlank()) {
        item(key = "${keyPrefix}_hdr") {
            M3SectionHeader(sectionTitle, badge = sectionBadge, hint = sectionHint)
        }
    } else {
        item(key = "${keyPrefix}_spacer") { Spacer(Modifier.height(4.dp)) }
    }

    val shouldCollapse = collapseUnavailable && query.isBlank()
    val enabledItems = if (shouldCollapse) visible.filter { it.enabled } else visible
    val disabledItems = if (shouldCollapse) visible.filter { !it.enabled } else emptyList()
    val totalSlots = enabledItems.size + (if (disabledItems.isNotEmpty()) 1 else 0)

    enabledItems.forEachIndexed { idx, spec ->
        item(key = spec.key) {
            M3DrillDownRow(
                title = spec.title,
                subtitle = spec.subtitle,
                trailingText = spec.trailingText,
                position = positionForIndex(idx, totalSlots),
                enabled = spec.enabled,
                badgeText = spec.badgeText,
                badgeTone = spec.badgeTone,
                onClick = spec.onClick
            )
        }
    }

    if (disabledItems.isNotEmpty()) {
        item(key = "${keyPrefix}_unavail") {
            UnavailableItemsAccordion(
                items = disabledItems,
                position = positionForIndex(enabledItems.size, totalSlots)
            )
        }
    }
    return true
}

@Composable
private fun UnavailableItemsAccordion(
    items: List<DrillItemSpec>,
    position: M3GroupPosition
) {
    var expanded by remember { mutableStateOf(false) }
    val shape = m3RowShape(position)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 1.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f), shape)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Tidak diekspos kernel (${items.size} item)",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Tutup daftar" else "Lihat daftar",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items.forEach { spec ->
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = spec.title,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                if (spec.trailingText.isNotBlank()) {
                                    Text(
                                        text = spec.trailingText,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                    )
                                }
                            }
                            if (spec.subtitle.isNotBlank()) {
                                Text(
                                    text = spec.subtitle,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageMeterCard(
    title: String,
    usedLabel: String,
    totalLabel: String,
    freeLabel: String,
    fraction: Float,
    shape: Shape = RoundedCornerShape(20.dp)
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val pct = (clamped * 100f).toInt()
    val semantic = LocalLynxSemanticColors.current
    val barColor = when {
        clamped >= 0.90f -> MaterialTheme.colorScheme.error
        clamped >= 0.78f -> semantic.warn
        else -> MaterialTheme.colorScheme.primary
    }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    color = MaterialTheme.colorScheme.onSurface
                )
                M3StatusBadge(
                    text = "Terpakai $pct%",
                    tone = when {
                        clamped >= 0.90f -> StatusTone.DANGER
                        clamped >= 0.78f -> StatusTone.WARN
                        else -> StatusTone.NEUTRAL
                    }
                )
            }
            LinearProgressIndicator(
                progress = { clamped },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                color = barColor,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Terpakai: $usedLabel",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Sisa: $freeLabel / $totalLabel",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

internal fun LazyListScope.renderChipGroupList(
    keyPrefix: String,
    sectionTitle: String? = null,
    groups: List<ChipGroupSpec>,
    query: String,
    sectionBadge: String? = null,
    sectionHint: String? = null
): Boolean {
    val visible = groups.mapNotNull { g ->
        if (g.chips.isEmpty()) return@mapNotNull null
        if (query.isBlank()) return@mapNotNull g
        val labelMatch = matchesQueryTokens(query, g.label, g.searchKeywords)
        if (labelMatch) {
            g
        } else {
            val matchingChips = g.chips.filter { matchesQueryTokens(query, g.label, g.searchKeywords, it) }
            if (matchingChips.isNotEmpty()) g.copy(chips = matchingChips) else null
        }
    }
    if (visible.isEmpty()) return false

    if (!sectionTitle.isNullOrBlank()) {
        item(key = "${keyPrefix}_hdr") {
            M3SectionHeader(sectionTitle, badge = sectionBadge, hint = sectionHint)
        }
    } else {
        item(key = "${keyPrefix}_spacer") { Spacer(Modifier.height(4.dp)) }
    }
    visible.forEachIndexed { idx, g ->
        item(key = g.key) {
            M3ChipGroupRow(
                label = g.label,
                chips = g.chips,
                position = positionForIndex(idx, visible.size),
                accent = g.accent
            )
        }
    }
    return true
}

private fun LazyListScope.renderEmptyTabCard(key: String, title: String, message: String) {
    item(key = key) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = message,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// ── Plain-Language Status Evaluators ──

private fun batteryTempBadge(tempC: String): Pair<String, StatusTone>? {
    val num = Regex("""-?\d+(?:[.,]\d+)?""").find(tempC)?.value?.replace(',', '.')?.toFloatOrNull() ?: return null
    return when {
        num > 43f -> "Perlu Perhatian" to StatusTone.DANGER
        num > 38f -> "Waspada" to StatusTone.WARN
        else -> "Aman" to StatusTone.SAFE
    }
}

private fun batteryHealthBadge(healthPct: String, healthApi: String): Pair<String, StatusTone>? {
    val pct = Regex("""(\d+)\s*%""").find(healthPct)?.groupValues?.getOrNull(1)?.toIntOrNull()
    if (pct != null && pct in 1..110) {
        return when {
            pct >= 85 -> "Aman" to StatusTone.SAFE
            pct >= 70 -> "Waspada" to StatusTone.WARN
            else -> "Perlu Perhatian" to StatusTone.DANGER
        }
    }
    val low = healthApi.lowercase(Locale.ROOT)
    return when {
        low.contains("good") || low.contains("baik") -> "Aman" to StatusTone.SAFE
        low.contains("overheat") || low.contains("dead") || low.contains("fail") || low.contains("panas") -> "Perlu Perhatian" to StatusTone.DANGER
        low.contains("cold") || low.contains("dingin") || low.contains("voltage") -> "Waspada" to StatusTone.WARN
        else -> null
    }
}

private fun flashPreEolBadge(preEol: String): Pair<String, StatusTone>? {
    val low = preEol.lowercase(Locale.ROOT)
    return when {
        low.contains("0x01") || low.contains("normal") -> "Aman" to StatusTone.SAFE
        low.contains("0x02") || low.contains("warning") || low.contains("80%") -> "Waspada" to StatusTone.WARN
        low.contains("0x03") || low.contains("urgent") || low.contains("critical") || low.contains("90%") -> "Perlu Perhatian" to StatusTone.DANGER
        else -> null
    }
}

private fun flashLifeTimeBadge(life: String): Pair<String, StatusTone>? {
    val hexMatch = Regex("""0x0?([0-9a-f]+)""", RegexOption.IGNORE_CASE).find(life)
    val hexVal = hexMatch?.groupValues?.getOrNull(1)?.toIntOrNull(16)
    if (hexVal != null && hexVal in 1..11) {
        return when {
            hexVal <= 6 -> "Aman" to StatusTone.SAFE
            hexVal <= 8 -> "Waspada" to StatusTone.WARN
            else -> "Perlu Perhatian" to StatusTone.DANGER
        }
    }
    val pct = Regex("""(\d+)\s*%""").findAll(life).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull()
    if (pct != null) {
        return when {
            pct <= 60 -> "Aman" to StatusTone.SAFE
            pct <= 80 -> "Waspada" to StatusTone.WARN
            else -> "Perlu Perhatian" to StatusTone.DANGER
        }
    }
    return null
}

private fun selinuxBadge(mode: String): Pair<String, StatusTone>? {
    val low = mode.lowercase(Locale.ROOT)
    return when {
        low.contains("enforcing") -> "Aman" to StatusTone.SAFE
        low.contains("permissive") -> "Waspada" to StatusTone.WARN
        low.contains("disabled") -> "Perlu Perhatian" to StatusTone.DANGER
        else -> null
    }
}

private fun verifiedBootBadge(vb: String): Pair<String, StatusTone>? {
    val low = vb.lowercase(Locale.ROOT)
    return when {
        low.contains("green") -> "Aman" to StatusTone.SAFE
        low.contains("yellow") || low.contains("orange") -> "Waspada" to StatusTone.WARN
        low.contains("red") -> "Perlu Perhatian" to StatusTone.DANGER
        else -> null
    }
}

private fun debuggingBadge(dbg: String): Pair<String, StatusTone>? {
    val low = dbg.lowercase(Locale.ROOT)
    return when {
        low.isBlank() || low == "—" -> null
        low.contains("aman") || low.contains("nonaktif") || low.contains("bersih") -> "Aman" to StatusTone.SAFE
        low.contains("tinggi") || low.contains("kritis") -> "Perlu Perhatian" to StatusTone.DANGER
        low.contains("adb") || low.contains("debug") || low.contains("aktif") || low.contains("risiko") -> "Waspada" to StatusTone.WARN
        else -> null
    }
}

private fun widevineBadge(level: String): Pair<String, StatusTone>? {
    val up = level.uppercase(Locale.ROOT)
    return when {
        up.contains("L1") -> "HD/4K" to StatusTone.SAFE
        up.contains("L2") -> "Terbatas" to StatusTone.WARN
        up.contains("L3") -> "SD" to StatusTone.WARN
        else -> null
    }
}

private fun thermalZoneTempTone(tempVal: String): Pair<String, StatusTone> {
    val num = Regex("""-?\d+(?:[.,]\d+)?""").find(tempVal)?.value?.replace(',', '.')?.toFloatOrNull()
        ?: return "" to StatusTone.NEUTRAL
    return when {
        num > 65f -> "Panas" to StatusTone.DANGER
        num > 45f -> "Waspada" to StatusTone.WARN
        else -> "Aman" to StatusTone.SAFE
    }
}

internal fun integrityBadgeFor(ig: PlayIntegrityReport): Pair<String, StatusTone> {
    if (!ig.isChecked) return "Belum diuji" to StatusTone.NEUTRAL
    val states = listOf(ig.keyboxState, ig.rootOfTrustState, ig.environmentState)
    val hasFail = states.any { it == "FAIL" }
    val hasWarn = states.any { it == "WARN" }
    return when {
        !hasFail && !hasWarn -> "Aman" to StatusTone.SAFE
        ig.crlRevoked -> "Perlu Perhatian" to StatusTone.DANGER
        ig.deviceLocked == false || ig.rootOfTrustState == "FAIL" -> "Waspada" to StatusTone.WARN
        hasFail -> "Perlu Perhatian" to StatusTone.DANGER
        else -> "Waspada" to StatusTone.WARN
    }
}

private fun splitSchedulerAndTcp(raw: String): Pair<String, String> {
    if (raw.isBlank()) return "" to ""
    val tcpMatch = TCP_PART_REGEX.find(raw)
    val tcp = tcpMatch?.value?.trim()?.removePrefix("TCP:")?.removePrefix("TCP")?.trim().orEmpty()
    val sched = if (tcpMatch != null) {
        raw.replace(tcpMatch.value, "").trim(' ', '·', '|', ';', ',')
    } else raw.trim()
    return sched to tcp
}

private fun formatFirstApiLevel(raw: String): String {
    if (raw.isBlank()) return ""
    val m = Regex("""API\s*(\d+)\s*\(([^)]+)\)""", RegexOption.IGNORE_CASE).find(raw.trim())
    return if (m != null) "${m.groupValues[2].trim()} (API ${m.groupValues[1]})" else raw.trim()
}

private fun formatCompactPreEol(raw: String): String {
    if (raw.isBlank()) return ""
    val low = raw.lowercase(Locale.ROOT)
    return when {
        low.contains("0x01") || low.contains("normal") -> "Normal"
        low.contains("0x02") || low.contains("warning") || low.contains("80%") -> "Waspada"
        low.contains("0x03") || low.contains("urgent") || low.contains("critical") || low.contains("90%") -> "Kritis"
        else -> raw.substringBefore('(').trim().ifBlank { raw }
    }
}

private fun formatKernelHeadline(full: String): String {
    if (full.isBlank()) return ""
    val clean = full.trim().removePrefix("Linux version ").trim()
    return clean.substringBefore(' ').ifBlank { clean }
}

private fun formatGkiStatus(raw: String): String {
    if (raw.isBlank()) return ""
    return if (raw.startsWith("Non-GKI / Vendor Kernel", ignoreCase = true)) {
        "Non-GKI / Kernel Vendor"
    } else raw
}

private fun formatSchedulerLabel(raw: String): String {
    if (raw.isBlank()) return ""
    return raw
        .replace(Regex("""\bEAS=1\b"""), "EAS (Hemat & Responsif)")
        .replace(Regex("""\bEAS=0\b"""), "HMP / Non-EAS")
}

private fun formatVerifiedBootState(raw: String): String {
    if (raw.isBlank()) return ""
    val low = raw.trim().lowercase(Locale.ROOT)
    return low.replaceFirstChar { it.uppercase(Locale.ROOT) }
}

private fun formatTrebleGsi(raw: String): Pair<String, String?> {
    if (raw.isBlank()) return "" to null
    val idx = raw.indexOf('(')
    return if (idx > 0 && raw.endsWith(")")) {
        raw.substring(0, idx).trim() to raw.substring(idx + 1, raw.length - 1).trim()
    } else {
        raw to null
    }
}

private fun unpackBootloaderFrp(raw: String): List<SpecEntry> {
    if (raw.isBlank()) return emptyList()
    val out = mutableListOf<SpecEntry>()
    val parts = raw.split("·").map { it.trim() }.filter { it.isNotBlank() }
    for (p in parts) {
        when {
            p.startsWith("FlashLocked=", true) -> {
                val v = p.substringAfter('=').trim()
                val labelVal = when (v) {
                    "1" -> "Terkunci (Locked)"
                    "0" -> "Terbuka (Unlocked)"
                    else -> v.ifBlank { "Tidak diketahui" }
                }
                val tone = when (v) {
                    "1" -> StatusTone.SAFE
                    "0" -> StatusTone.WARN
                    else -> StatusTone.NEUTRAL
                }
                out += SpecEntry(
                    label = "Status Kunci Bootloader",
                    value = labelVal,
                    badgeText = when (v) {
                        "1" -> "Aman"
                        "0" -> "Waspada"
                        else -> null
                    },
                    badgeTone = tone
                )
            }
            p.startsWith("OEMUnlock=", true) -> {
                val v = p.substringAfter('=').trim()
                out += SpecEntry(
                    label = "Izin Buka Bootloader (OEM)",
                    value = v,
                    badgeText = if (v.equals("Diizinkan", true)) "Waspada" else "Aman",
                    badgeTone = if (v.equals("Diizinkan", true)) StatusTone.WARN else StatusTone.SAFE
                )
            }
            p.startsWith("FRP Partition=", true) -> {
                out += SpecEntry("Lokasi Partisi FRP", p.substringAfter('=').trim(), mono = true)
            }
            else -> out += SpecEntry("Bootloader & FRP", p, mono = true)
        }
    }
    return out
}

private fun unpackKernelMitigations(raw: String): List<SpecEntry> {
    if (raw.isBlank()) return emptyList()
    val out = mutableListOf<SpecEntry>()
    for (p in raw.split("·").map { it.trim() }.filter { it.isNotBlank() }) {
        when {
            p.startsWith("Kernel KASLR=", true) -> {
                val v = p.substringAfter('=').trim()
                out += SpecEntry("Kernel KASLR", v, hint = "Mengacak alamat memori kernel agar sulit dieksploitasi.")
            }
            p.startsWith("Userspace ASLR=", true) -> {
                val v = p.substringAfter('=').trim()
                out += SpecEntry("Userspace ASLR", v, hint = "Mengacak alamat memori aplikasi saat berjalan.")
            }
            p.startsWith("kptr_restrict=", true) -> {
                val v = p.substringAfter('=').trim()
                val label = when (v) {
                    "2" -> "Disembunyikan penuh (2)"
                    "1" -> "Terbatas (1)"
                    "0" -> "Terbuka (0)"
                    else -> v
                }
                out += SpecEntry("Proteksi Alamat Kernel (kptr_restrict)", label, mono = true)
            }
            else -> out += SpecEntry("Mitigasi Kernel", p, mono = true)
        }
    }
    return out
}

private fun unpackTzdataAndFonts(raw: String): List<SpecEntry> {
    if (raw.isBlank()) return emptyList()
    val parts = raw.split("·").map { it.trim() }.filter { it.isNotBlank() }
    val out = mutableListOf<SpecEntry>()
    for (p in parts) {
        when {
            p.startsWith("tzdata", true) -> {
                out += SpecEntry("Database Zona Waktu", p.removePrefix("tzdata").trim().ifBlank { p })
            }
            p.contains("font", true) -> {
                val count = p.replace(Regex("[^0-9]"), "")
                out += SpecEntry("Jumlah Font Sistem", if (count.isNotBlank()) "$count berkas" else p)
            }
            else -> out += SpecEntry("Zona Waktu & Font", p)
        }
    }
    return out
}

private fun extractPsiSection(psiSummary: String, sectionKey: String): String {
    if (psiSummary.isBlank()) return ""
    if (psiSummary.contains("tidak aktif", true)) return if (sectionKey == "MEMORY") psiSummary else ""
    val found = psiSummary.split("·")
        .map { it.trim() }
        .firstOrNull { it.startsWith("$sectionKey ", ignoreCase = true) }
        ?: return ""
    return found.removePrefix(sectionKey).removePrefix(sectionKey.lowercase(Locale.ROOT)).trim()
}

private fun unpackVmTuning(raw: String): List<SpecEntry> {
    if (raw.isBlank()) return emptyList()
    val out = mutableListOf<SpecEntry>()
    val vfs = Regex("""vfs=([^\s·]+)""", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.getOrNull(1)
    val dirty = Regex("""dirty=([^\s·]+)""", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.getOrNull(1)
    val minFree = Regex("""min_free=([^\s·]+)""", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.getOrNull(1)
    if (!vfs.isNullOrBlank()) {
        out += SpecEntry("Tekanan Cache VFS", vfs, hint = "Makin tinggi = cache berkas lebih cepat dibebaskan untuk RAM.")
    }
    if (!dirty.isNullOrBlank()) {
        out += SpecEntry("Batas Dirty Ratio", dirty, hint = "Batas data tertunda di RAM sebelum wajib ditulis ke penyimpanan.")
    }
    if (!minFree.isNullOrBlank()) {
        out += SpecEntry("Cadangan Memori Min", minFree, hint = "Ruang RAM minimum yang selalu dijaga tetap kosong oleh kernel.")
    }
    if (out.isEmpty()) out += SpecEntry("Parameter VM", raw, mono = true)
    return out
}

private fun unpackStorageEncryption(raw: String): List<SpecEntry> {
    if (raw.isBlank()) return emptyList()
    val parts = raw.split("·").map { it.trim() }.filter { it.isNotBlank() && it != "—" }
    if (parts.isEmpty()) return emptyList()
    val out = mutableListOf<SpecEntry>()
    val encType = parts.firstOrNull()
    if (!encType.isNullOrBlank()) {
        val friendly = when (encType.uppercase(Locale.ROOT)) {
            "FILE" -> "Enkripsi Berkas (FBE)"
            "BLOCK" -> "Enkripsi Blok (FDE)"
            "NONE" -> "Tidak terenkripsi"
            else -> encType
        }
        out += SpecEntry("Tipe Enkripsi", friendly)
    }
    var hasTrim = false
    for (p in parts.drop(1)) {
        when {
            p.contains("trim", true) || p.contains("discard", true) -> hasTrim = true
            p.equals("inlinecrypt", true) -> out += SpecEntry("Akselerasi Enkripsi", "Inline Crypto (hardware)")
            else -> out += SpecEntry("Mode Nama File", p, mono = true)
        }
    }
    if (hasTrim) {
        out += SpecEntry("TRIM / Discard", "Aktif", badgeText = "Aman", badgeTone = StatusTone.SAFE, hint = "Membantu menjaga kecepatan tulis flash jangka panjang.")
    }
    return out
}

private fun formatInodesLocale(raw: String): String {
    if (raw.isBlank()) return ""
    val nf = NumberFormat.getIntegerInstance(Locale.getDefault())
    return NUMBER_TOKEN_REGEX.replace(raw) { m ->
        m.value.toLongOrNull()?.let { nf.format(it) } ?: m.value
    }
}

private fun summarizeMountFlags(accessMode: String, flags: String): String {
    val tokens = flags.split(",").map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.toSet()
    val parts = mutableListOf<String>()
    parts += if (accessMode.equals("RW", true) || "rw" in tokens) "Baca-Tulis" else "Hanya Baca"
    if ("discard" in tokens) parts += "TRIM aktif"
    if ("inlinecrypt" in tokens) parts += "Enkripsi Inline"
    if ("noatime" in tokens || "relatime" in tokens) parts += "Akses cepat"
    if ("nosuid" in tokens && "nodev" in tokens) parts += "Terisolasi"
    return parts.joinToString(" · ") + "  (ketuk detail flags)"
}

private fun splitUptimeAndDeepSleep(raw: String): Pair<String, String> {
    if (raw.isBlank()) return "" to ""
    val parts = raw.split("·").map { it.trim() }
    val uptime = parts.firstOrNull().orEmpty()
    val sleep = parts.drop(1).joinToString(" · ").removePrefix("Deep Sleep").trim()
    return uptime to sleep
}

private fun unpackUsbTypeC(raw: String): List<SpecEntry> {
    if (raw.isBlank()) return emptyList()
    if (!raw.contains("|") && !raw.contains("=")) {
        return listOf(SpecEntry("USB Type-C Port", raw))
    }
    val out = mutableListOf<SpecEntry>()
    val tokens = raw.split("|").map { it.trim() }.filter { it.isNotBlank() }
    for (tok in tokens) {
        when {
            tok.startsWith("ori=", true) -> {
                val v = tok.substringAfter("=").trim()
                val label = when (v.lowercase(Locale.ROOT)) {
                    "normal" -> "Normal"
                    "reverse" -> "Terbalik"
                    "unknown", "" -> "Belum terdeteksi"
                    else -> v
                }
                out += SpecEntry("Orientasi Kabel USB-C", label)
            }
            tok.startsWith("pwr=", true) -> {
                val v = tok.substringAfter("=").trim()
                val label = when {
                    v.contains("[sink]") || v.equals("sink", true) -> "Penerima Daya (Sink)"
                    v.contains("[source]") || v.equals("source", true) -> "Pemasok Daya (Source)"
                    v.isBlank() -> "—"
                    else -> v
                }
                out += SpecEntry("Peran Daya (Power Role)", label)
            }
            tok.startsWith("data=", true) -> {
                val v = tok.substringAfter("=").trim()
                val label = when {
                    v.contains("[device]") || v.equals("device", true) -> "Perangkat (Device)"
                    v.contains("[host]") || v.equals("host", true) -> "Host (OTG)"
                    v.isBlank() -> "—"
                    else -> v
                }
                out += SpecEntry("Peran Data (Data Role)", label)
            }
        }
    }
    if (out.isEmpty()) out += SpecEntry("USB Type-C Port", raw, mono = true)
    return out
}

private fun unpackAudioHardwareLatency(raw: String): Pair<List<SpecEntry>, List<String>> {
    if (raw.isBlank()) return emptyList<SpecEntry>() to emptyList()
    val entries = mutableListOf<SpecEntry>()
    val chips = mutableListOf<String>()
    for (part in raw.split("·").map { it.trim() }.filter { it.isNotBlank() }) {
        when {
            part.contains("Hz", true) -> entries += SpecEntry("Sample Rate", part.removePrefix("Sample Rate:").trim())
            part.contains("Buffer", true) -> entries += SpecEntry("Buffer Latensi", part.removePrefix("Buffer").trim())
            part.contains("Mic", true) -> entries += SpecEntry("Jumlah Mikrofon", part.replace(Regex("(?i)mic"), "mikrofon").trim())
            else -> chips += part
        }
    }
    return entries to chips
}

private fun splitNnapiOpenCl(raw: String): Pair<String, String> {
    if (raw.isBlank()) return "" to ""
    val parts = raw.split(Regex("""\s*·\s*OpenCL:\s*""", RegexOption.IGNORE_CASE), limit = 2)
    return parts.getOrNull(0)?.trim().orEmpty() to parts.getOrNull(1)?.trim().orEmpty()
}

private fun cameraLevelMeaning(level: String): String = when (level.uppercase(Locale.ROOT)) {
    "LEVEL_3" -> "Kontrol pro penuh + RAW & YUV bersamaan"
    "FULL" -> "Kontrol manual penuh & RAW (dukungan GCam terbaik)"
    "LIMITED" -> "Sebagian fitur manual didukung"
    "LEGACY" -> "Mode dasar tanpa kontrol manual Camera2"
    else -> ""
}

private fun parseReadableBytes(text: String): Double? {
    val m = Regex("""(\d+(?:[.,]\d+)?)\s*(B|KB|KiB|MB|MiB|GB|GiB|TB|TiB)""", RegexOption.IGNORE_CASE).find(text) ?: return null
    val num = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
    val mult = when (m.groupValues[2].lowercase(Locale.ROOT)) {
        "b" -> 1.0
        "kb" -> 1_000.0
        "kib" -> 1_024.0
        "mb" -> 1_000_000.0
        "mib" -> 1_048_576.0
        "gb" -> 1_000_000_000.0
        "gib" -> 1_073_741_824.0
        "tb" -> 1_000_000_000_000.0
        "tib" -> 1_099_511_627_776.0
        else -> return null
    }
    return num * mult
}

private fun buildNoviceIntegritySummary(ig: PlayIntegrityReport): Triple<Pair<String, StatusTone>, String, String> {
    val badge = integrityBadgeFor(ig)
    val states = listOf(ig.keyboxState, ig.rootOfTrustState, ig.environmentState)
    val hasFail = states.any { it == "FAIL" }
    val hasWarn = states.any { it == "WARN" }
    return when {
        !hasFail && !hasWarn -> Triple(
            badge,
            "Sertifikat keamanan hardware perangkat valid dan tidak terdeteksi masalah pada proses boot maupun lingkungan sistem.",
            "Tidak perlu tindakan khusus. Anda dapat memeriksa status resmi Play Store lewat tombol di bawah jika diperlukan."
        )
        ig.crlRevoked -> Triple(
            badge,
            "Kunci sertifikat keamanan perangkat tercatat sudah dicabut oleh Google. Beberapa aplikasi bank atau streaming mungkin menolak berjalan.",
            "Hal ini umum terjadi jika bootloader terbuka atau kunci kustom telah dinonaktifkan. Cek status perangkat resmi di Play Store."
        )
        ig.deviceLocked == false || ig.rootOfTrustState == "FAIL" -> Triple(
            badge,
            "Status penguncian boot perangkat tidak dalam kondisi terkunci pabrikan. Ini normal untuk perangkat yang dimodifikasi, tetapi beberapa aplikasi sensitif dapat membatasi akses.",
            "Jika Anda pengguna harian yang membutuhkan aplikasi perbankan, pertimbangkan menggunakan konfigurasi sistem standar tanpa modifikasi boot."
        )
        hasFail -> Triple(
            badge,
            "Pemeriksaan keamanan menemukan kondisi yang tidak sesuai standar pabrik pada sertifikat atau lingkungan sistem.",
            "Buka Detail Teknis di bawah untuk melihat ringkasan, lalu cocokkan dengan hasil pemeriksaan resmi di Play Store."
        )
        else -> Triple(
            badge,
            "Perangkat dapat digunakan normal, namun ada beberapa catatan teknis (misalnya fitur kunci tidak lengkap atau hasil cek parsial).",
            "Anda dapat mencoba cek ulang saat terhubung internet stabil atau memeriksa status resmi di Play Store."
        )
    }
}

private fun sanitizeCmdlineToken(key: String, value: String): String {
    return if (PERSONAL_KEY_REGEX.containsMatchIn(key)) "••••••••" else value
}

private fun sanitizePropValue(key: String, value: String): String {
    return if (PERSONAL_KEY_REGEX.containsMatchIn(key)) "••••••••" else value
}

private fun maskSimSlotText(slot: String, index: Int, privacyShield: Boolean): String {
    if (privacyShield) {
        val low = slot.lowercase(Locale.ROOT)
        return if (low.contains("kosong") || low.contains("absent")) slot else "SIM ${index + 1}: [Disensor]"
    }
    return PERSONAL_DIGIT_RUN_REGEX.replace(slot, "••••••••")
}

// ── TAB 1: RINGKASAN (DEVICE OVERVIEW, HEALTH BADGES, FULL BENTO, TELECOM IDS) ──

internal fun LazyListScope.identityTabItems(
    state: DeviceInfoUiState,
    onSelectTab: (DeviceInfoTab) -> Unit,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onCopied: (String) -> Unit
): Boolean {
    val id = state.identity
    val sys = state.system
    val bat = state.battery
    val mem = state.memory
    val ig = state.playIntegrity
    val q = state.searchQuery.trim()
    var emitted = false

    if (id.isSpoofed) {
        emitted = true
        item(key = "id_spoof_banner") {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.errorContainer
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Terdeteksi SoC Spoofer Aktif",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = buildString {
                                append("Konflik terdeteksi: ")
                                append(id.spoofReason.ifBlank { "${id.socReportedProp} vs ${id.socGroundTruth}" })
                                if (id.spoofSuspectModules.isNotBlank()) {
                                    val modTxt = if (state.privacyShield) "[Disembunyikan]" else id.spoofSuspectModules
                                    append("\nSumber / Modul: $modTxt")
                                }
                            },
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }
    }

    if (q.isEmpty()) {
        emitted = true
        // Hero Device Card with compact 4-chip summary
        item(key = "id_hero") {
            val heroChips = buildList {
                if (sys.androidVersion.isNotBlank()) add(sys.androidVersion)
                if (mem.totalRamReadable.isNotBlank()) add("${mem.totalRamReadable} RAM")
                if (mem.storageTotalReadable.isNotBlank()) add(mem.storageTotalReadable)
                if (bat.levelPercent > 0) add("${bat.levelPercent}%")
            }
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Smartphone,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = id.model.ifBlank { "Memindai perangkat..." },
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = id.socMarketing.ifBlank { id.socGroundTruth.ifBlank { "Membaca hardware asli..." } },
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (heroChips.isNotEmpty()) {
                        HeroSummaryChips(heroChips)
                    }
                }
            }
        }

        // Kartu Status Kesehatan Cepat
        item(key = "id_health_hdr") {
            M3SectionHeader(
                title = "Status Kesehatan Cepat",
                hint = "Ketuk kartu untuk membuka detail lengkap."
            )
        }
        item(key = "id_health_grid") {
            val tempBadge = batteryTempBadge(bat.tempC)
            val batHealthBadge = batteryHealthBadge(bat.estimatedHealthPct, bat.health)
            val eolBadge = flashPreEolBadge(mem.storagePreEol)
            val seBadge = selinuxBadge(sys.selinuxMode.ifBlank { id.selinuxMode })
            val intBadge = integrityBadgeFor(ig)

            val tempReady = bat.tempC.isNotBlank()
            val healthVal = bat.estimatedHealthPct.takeIf { it.isNotBlank() && it != "—" }
                ?: bat.health.takeIf { it.isNotBlank() && it != "—" }.orEmpty()
            val eolVal = formatCompactPreEol(mem.storagePreEol)
            val seVal = sys.selinuxMode.ifBlank { id.selinuxMode }

            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HealthSummaryTile(
                        title = "Suhu Baterai",
                        value = if (tempReady) bat.tempC else "Memindai...",
                        isLoading = !tempReady,
                        badge = tempBadge,
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 6.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { onSelectTab(DeviceInfoTab.BATTERY) }
                    )
                    HealthSummaryTile(
                        title = "Health Baterai",
                        value = if (healthVal.isNotBlank()) healthVal else "Memindai...",
                        isLoading = healthVal.isBlank(),
                        badge = batHealthBadge,
                        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { onSelectTab(DeviceInfoTab.BATTERY) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HealthSummaryTile(
                        title = "Flash Pre-EOL",
                        value = if (eolVal.isNotBlank()) eolVal else "Memindai...",
                        isLoading = eolVal.isBlank(),
                        badge = eolBadge,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { onSelectTab(DeviceInfoTab.PARTITIONS) }
                    )
                    HealthSummaryTile(
                        title = "SELinux",
                        value = if (seVal.isNotBlank()) seVal else "Memindai...",
                        isLoading = seVal.isBlank(),
                        badge = seBadge,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { onSelectTab(DeviceInfoTab.SYSTEM) }
                    )
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 50.dp)
                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp))
                        .clickable { onSelectTab(DeviceInfoTab.SYSTEM) },
                    shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Integritas & Key Attestation", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = if (ig.isChecked) ig.securityLevel else "Ketuk untuk uji di tab Sistem",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        M3StatusBadge(text = intBadge.first, tone = intBadge.second)
                    }
                }
            }
        }

        // Compact 3x3 Balanced Bento Grid (~234dp total height so Identitas starts on Screen 1!)
        item(key = "id_bento_hdr") { M3SectionHeader("Akses Cepat") }
        item(key = "id_bento_grid") {
            val appsBadge = if (state.installedApps.isNotEmpty()) "${state.installedApps.size}" else null
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CompactBentoTile(
                        icon = Icons.Default.Security,
                        title = "Sistem",
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 6.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { onSelectTab(DeviceInfoTab.SYSTEM) }
                    )
                    CompactBentoTile(
                        icon = Icons.Default.Memory,
                        title = "SoC & GPU",
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { onSelectTab(DeviceInfoTab.SOC_GPU) }
                    )
                    CompactBentoTile(
                        icon = Icons.Default.Speed,
                        title = "RAM",
                        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { onSelectTab(DeviceInfoTab.MEMORY) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CompactBentoTile(
                        icon = Icons.Default.Storage,
                        title = "Penyimpanan",
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { onSelectTab(DeviceInfoTab.PARTITIONS) }
                    )
                    CompactBentoTile(
                        icon = Icons.Default.BatteryChargingFull,
                        title = "Baterai",
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { onSelectTab(DeviceInfoTab.BATTERY) }
                    )
                    CompactBentoTile(
                        icon = Icons.Default.Tv,
                        title = "Layar & Media",
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { onSelectTab(DeviceInfoTab.DISPLAY_MEDIA) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CompactBentoTile(
                        icon = Icons.Default.CameraAlt,
                        title = "Kamera",
                        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 6.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { onSelectTab(DeviceInfoTab.CAMERA_NET) }
                    )
                    CompactBentoTile(
                        icon = Icons.Default.Router,
                        title = "Jaringan",
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { onSelectTab(DeviceInfoTab.DRIVERS) }
                    )
                    CompactBentoTile(
                        icon = Icons.Default.Apps,
                        title = "Aplikasi",
                        badgeText = appsBadge,
                        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 6.dp, bottomEnd = 20.dp),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { onSelectTab(DeviceInfoTab.APPS) }
                    )
                }
            }
        }
    }

    // Identitas Model & Hardware (Board/Hardware deduplicated; SoC Ground Truth & Properti Sistem adjacent; Fingerprint & Root moved to Tab 2!)
    val boardHwValue = when {
        id.board.isNotBlank() && id.board.equals(id.hardware, ignoreCase = true) -> id.board
        id.board.isNotBlank() && id.hardware.isNotBlank() -> "${id.board} / ${id.hardware}"
        else -> id.board.ifBlank { id.hardware }
    }
    emitted = renderSpecGroup(
        keyPrefix = "id_specs",
        sectionTitle = "Identitas Model & Hardware",
        sectionHint = "Tahan baris spesifikasi mana pun untuk menyalin.",
        entries = listOf(
            SpecEntry("Pabrikan", id.manufacturer),
            SpecEntry("Merek", id.brand),
            SpecEntry("Model", id.model),
            SpecEntry("Kode Perangkat", id.deviceCodename),
            SpecEntry("Produk", id.product),
            SpecEntry("Board / Hardware", boardHwValue),
            SpecEntry("SoC Ground Truth", id.socGroundTruth, hint = "Terbaca langsung dari hardware kernel (tahan spoofer)"),
            SpecEntry("SoC Properti Sistem", id.socReportedProp, isDanger = id.isSpoofed),
            SpecEntry("Node Verifikasi Kernel", id.socGroundTruthPath, mono = true),
            SpecEntry("Rilis Android Awal", formatFirstApiLevel(id.firstApiLevel))
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    // Identitas Pribadi & Telekomunikasi ONLY (Chip Die ID -> Tab 3, Widevine ID -> Tab 7, BT MAC & WAN IP -> Tab 9)
    emitted = renderSpecGroup(
        keyPrefix = "id_sensitive",
        sectionTitle = "Identitas Pribadi & Telekomunikasi",
        sectionBadge = "Tersensor default",
        sectionHint = "Ketuk untuk melihat sementara, tahan untuk menyalin. Aktifkan ikon Perisai di atas untuk mengunci semua.",
        entries = listOf(
            SpecEntry("IMEI 1", id.imei1, mono = true, sensitive = true),
            SpecEntry("IMEI 2", id.imei2, mono = true, sensitive = true),
            SpecEntry("IMSI", id.imsi, mono = true, sensitive = true),
            SpecEntry("ICCID (Serial SIM)", id.iccid, mono = true, sensitive = true),
            SpecEntry("Nomor Telepon (MSISDN)", id.phoneNumber, mono = true, sensitive = true),
            SpecEntry("Android ID (SSAID)", id.androidIdSsaid, mono = true, sensitive = true),
            SpecEntry("GSF ID (Google Services)", id.gsfIdReal, mono = true, sensitive = true),
            SpecEntry("Hardware Serial", id.hardwareSerial, mono = true, sensitive = true)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    if (!emitted && q.isEmpty()) {
        renderEmptyTabCard(
            key = "id_empty",
            title = "Data ringkasan belum tersedia",
            message = "Tarik atau tekan tombol Segarkan di atas untuk memuat ulang identitas perangkat."
        )
    }
    return emitted
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroSummaryChips(chips: List<String>) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        chips.forEach { chip ->
            Text(
                text = chip,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun CompactBentoTile(
    icon: ImageVector,
    title: String,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 72.dp)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = title,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!badgeText.isNullOrBlank()) {
                Text(
                    text = "$badgeText app",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun HealthSummaryTile(
    title: String,
    value: String,
    isLoading: Boolean = false,
    badge: Pair<String, StatusTone>?,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 74.dp)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                fontSize = if (isLoading) 12.sp else 13.5.sp,
                lineHeight = 16.sp,
                fontWeight = if (isLoading) FontWeight.Normal else FontWeight.SemiBold,
                color = if (isLoading) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (badge != null) {
                M3StatusBadge(text = badge.first, tone = badge.second)
            }
        }
    }
}

// ── TAB 2: SISTEM & KEAMANAN (OS, KEY ATTESTATION, SECURITY HAL, KERNEL, RUNTIME) ──

internal fun LazyListScope.systemTabItems(
    state: DeviceInfoUiState,
    context: Context,
    onRunPlayIntegrity: () -> Unit,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onCopied: (String) -> Unit
): Boolean {
    val sys = state.system
    val id = state.identity
    val ig = state.playIntegrity
    val dr = state.driversHardware
    val q = state.searchQuery.trim()
    val (schedOnly, _) = splitSchedulerAndTcp(sys.schedulerAndTcp)
    val (gsiHead, gsiHint) = formatTrebleGsi(sys.trebleGsiRecommendation)
    var emitted = false

    // OS & Firmware (Bootloader moved near Bootloader & FRP; Build Fingerprint moved here from Tab 1!)
    emitted = renderSpecGroup(
        keyPrefix = "sys_os",
        sectionTitle = "OS & Firmware",
        entries = listOf(
            SpecEntry("Versi Android", sys.androidVersion),
            SpecEntry("API Level", sys.apiLevel),
            SpecEntry("Security Patch", sys.securityPatch),
            SpecEntry("Build ID", sys.buildId, mono = true),
            SpecEntry("Build Type", sys.buildType),
            SpecEntry("Build Tags", sys.buildTags),
            SpecEntry("Build Incremental", sys.buildIncremental, mono = true),
            SpecEntry("Build Date", sys.buildDate),
            SpecEntry("Build Fingerprint", id.buildFingerprint, mono = true),
            SpecEntry("Active Slot", sys.activeSlot),
            SpecEntry("Dynamic Partitions", sys.dynamicPartitions),
            SpecEntry("Project Treble", sys.trebleVndk),
            SpecEntry("Rekomendasi Treble / GSI", gsiHead, mono = true, hint = gsiHint),
            SpecEntry("Bahasa & Zona Waktu", sys.languageTimezone)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    // Key Attestation & Integritas (moved from Tab 1! 3-part novice summary + raw expandable technical details)
    val showIntegrity = q.isEmpty() || matchesQueryTokens(
        q,
        "key attestation integritas keybox crl root trust boot play store keamanan"
    )
    if (showIntegrity) {
        emitted = true
        item(key = "sys_pi_hdr") {
            M3SectionHeader(
                title = "Key Attestation & Integritas",
                badge = "On-demand",
                hint = "Memeriksa apakah sertifikat keamanan perangkat asli dan belum dicabut (hanya dijalankan saat diminta)."
            )
        }
        item(key = "sys_pi_card") {
            var showRawTech by remember { mutableStateOf(false) }
            val novice = remember(ig) { if (ig.isChecked) buildNoviceIntegritySummary(ig) else null }

            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "Pemeriksaan Keamanan Sertifikat",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (ig.isChecked) ig.securityLevel else "Tekan Cek Sekarang untuk memverifikasi status kunci keamanan & daftar pencabutan Google.",
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = onRunPlayIntegrity,
                            enabled = !state.isIntegrityChecking,
                            shape = CircleShape,
                            modifier = Modifier.heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        ) {
                            if (state.isIntegrityChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Menguji", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            } else {
                                Text(
                                    text = if (ig.isChecked) "Uji Ulang" else "Cek Sekarang",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (ig.isChecked && novice != null) {
                        val (statusBadge, meaning, nextStep) = novice
                        // 3-Part Novice Summary: Status, Artinya untuk Anda, Langkah disarankan
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Status:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    M3StatusBadge(text = statusBadge.first, tone = statusBadge.second)
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Artinya untuk Anda", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                    Text(meaning, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Langkah disarankan", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                    Text(nextStep, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                onClick = { showRawTech = !showRawTech },
                                shape = CircleShape,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text(if (showRawTech) "Sembunyikan Detail" else "Detail Teknis", fontSize = 12.sp, maxLines = 1)
                            }
                            TextButton(
                                onClick = {
                                    runCatching {
                                        val intent = context.packageManager.getLaunchIntentForPackage("com.android.vending")
                                        if (intent != null) {
                                            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                            context.startActivity(intent)
                                        } else {
                                            onCopied("Play Store tidak ditemukan di perangkat ini")
                                        }
                                    }.onFailure { e ->
                                        onCopied("Gagal membuka Play Store: ${e.message ?: e.javaClass.simpleName}")
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Buka Play Store", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        AnimatedVisibility(visible = showRawTech) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val crlVal = ig.crlStatus + if (ig.crlRevokedSerial.isNotBlank()) {
                                    val ser = if (state.privacyShield) "••••••••" else ig.crlRevokedSerial
                                    " ($ser)"
                                } else ""
                                Text(
                                    text = "Keybox: ${ig.keyboxState} (${ig.keyboxLabel})\nGoogle CRL: $crlVal\nRoot of Trust: ${ig.rootOfTrustState} · locked=${ig.deviceLocked ?: "—"} · ${ig.verifiedBootState}\nLingkungan: ${ig.environmentState} (${ig.environmentLabel})",
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (ig.forensicItems.isNotEmpty()) {
                                    val maskedItems = ig.forensicItems.map { fi ->
                                        val isPersonal = FORENSIC_PERSONAL_REGEX.containsMatchIn(fi.label)
                                        val isShieldExtra = state.privacyShield && FORENSIC_SHIELD_EXTRA_REGEX.containsMatchIn(fi.label)
                                        if (isPersonal || isShieldExtra) fi.copy(value = "••••••••") else fi
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            onOpenSheet(
                                                DetailSheetPayload(
                                                    title = "Forensik X.509 & Google CRL",
                                                    subtitle = "AndroidKeyStore attestation & status revokasi (serial pribadi disensor)",
                                                    searchable = true,
                                                    items = maskedItems
                                                )
                                            )
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    ) {
                                        Text("Buka Forensik Lengkap (${maskedItems.size})", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Keamanan Hardware & Boot (Audit Risiko Debugging under Verified Boot; Bootloader grouped with Bootloader & FRP; Enkripsi & Lingkungan Root included!)
    val seBadge = selinuxBadge(sys.selinuxMode)
    val vbBadge = verifiedBootBadge(sys.verifiedBootState)
    val dbgBadge = debuggingBadge(sys.debuggingRiskSummary)
    val securityEntries = buildList {
        add(
            SpecEntry(
                label = "SELinux Mode",
                value = sys.selinuxMode,
                badgeText = seBadge?.first,
                badgeTone = seBadge?.second ?: StatusTone.NEUTRAL,
                hint = "Enforcing = Proteksi sistem aktif penuh."
            )
        )
        add(
            SpecEntry(
                label = "Verified Boot State",
                value = formatVerifiedBootState(sys.verifiedBootState),
                badgeText = vbBadge?.first,
                badgeTone = vbBadge?.second ?: StatusTone.NEUTRAL,
                hint = "Green = Sistem terverifikasi asli pabrikan."
            )
        )
        add(
            SpecEntry(
                label = "Audit Risiko Debugging",
                value = sys.debuggingRiskSummary,
                badgeText = dbgBadge?.first,
                badgeTone = dbgBadge?.second ?: StatusTone.NEUTRAL,
                hint = "Matikan saat tidak dipakai untuk keamanan perbankan."
            )
        )
        add(SpecEntry("DM-Verity Mode", sys.dmVerityMode))
        add(SpecEntry("AVB VBMeta Digest", sys.vbmetaDigest, mono = true))
        add(SpecEntry("Enkripsi Penyimpanan", sys.encryptionState))
        add(SpecEntry("Lingkungan Root", sys.rootEnvironment.ifBlank { id.rootEnvironment }))
        add(SpecEntry("Bootloader", sys.bootloader, mono = true))
        addAll(unpackBootloaderFrp(sys.bootloaderFrpStatus))
        add(SpecEntry("Hardware Security HAL", dr.securityHalSummary))
        add(SpecEntry("Biometrik Perangkat", dr.biometricDetail))
        add(SpecEntry("Fingerprint Sensor IC", dr.fingerprintChip))
        addAll(unpackKernelMitigations(sys.kernelMitigations))
        add(SpecEntry("Sertifikat CA (System / User)", sys.caCertificatesSummary))
    }
    emitted = renderSpecGroup(
        keyPrefix = "sys_sec",
        sectionTitle = "Keamanan Hardware & Boot",
        sectionHint = "Proteksi berlapis dari proses startup hingga sensor kunci layar.",
        entries = securityEntries,
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    // Kernel Linux
    val kernelShort = formatKernelHeadline(sys.kernelVersionFull)
    val kernelHint = sys.kernelVersionFull.takeIf { it.isNotBlank() && it.trim() != kernelShort }
    emitted = renderSpecGroup(
        keyPrefix = "sys_kernel",
        sectionTitle = "Kernel Linux",
        entries = listOf(
            SpecEntry("Versi Kernel", kernelShort, mono = true, hint = kernelHint),
            SpecEntry("Status GKI / KMI", formatGkiStatus(sys.gkiKmiStatus), hint = "KMI = standar kompatibilitas kernel Android modern."),
            SpecEntry("Page Size Kernel", sys.kernelPageSize.replace("(Standard)", "(Standar)")),
            SpecEntry("Scheduler Kernel", formatSchedulerLabel(schedOnly), mono = true)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    // Inspeksi Kernel & Properti Sistem (truly personal values ALWAYS masked by default!)
    val cmdTokens = sys.kernelCmdline.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.map { tok ->
        val eq = tok.indexOf('=')
        if (eq > 0) {
            val k = tok.substring(0, eq)
            val v = sanitizeCmdlineToken(k, tok.substring(eq + 1))
            DetailSheetItem(label = k, value = v, mono = true)
        } else {
            DetailSheetItem(label = tok, value = "Flag aktif", mono = true)
        }
    }
    val kernelDrills = listOf(
        DrillItemSpec(
            key = "sys_exp_cmdline",
            title = "Kernel Command Line (/proc/cmdline)",
            subtitle = if (cmdTokens.isNotEmpty()) "Parameter boot kernel (serial, IMEI & ID pribadi otomatis disensor)" else "Tidak dapat dibaca di perangkat ini (butuh root)",
            trailingText = if (cmdTokens.isNotEmpty()) "${cmdTokens.size} param" else "0",
            enabled = cmdTokens.isNotEmpty(),
            searchKeywords = "cmdline boot parameter",
            onClick = { onOpenSheet(DetailSheetPayload("Kernel Command Line", "/proc/cmdline (${cmdTokens.size} parameter)", true, cmdTokens)) }
        ),
        DrillItemSpec(
            key = "sys_exp_kconfig",
            title = "Kernel Config (/proc/config.gz)",
            subtitle = if (sys.kernelConfigItems.isNotEmpty()) "Fitur kernel aktif (HZ, PREEMPT, LTO, BPF, EROFS)" else "Config kernel tidak diekspos (/proc/config.gz kosong)",
            trailingText = if (sys.kernelConfigItems.isNotEmpty()) "${sys.kernelConfigItems.size} cfg" else "0",
            enabled = sys.kernelConfigItems.isNotEmpty(),
            searchKeywords = "config.gz kconfig kernel",
            onClick = { onOpenSheet(DetailSheetPayload("Kernel Config", "/proc/config.gz", true, sys.kernelConfigItems)) }
        ),
        DrillItemSpec(
            key = "sys_exp_modules",
            title = "Kernel Modules (.ko)",
            subtitle = if (dr.kernelModules.isNotEmpty()) "Daftar modul driver .ko yang sedang dimuat (/proc/modules)" else "0 modul terpisah (driver menyatu di kernel)",
            trailingText = if (dr.kernelModules.isNotEmpty()) "${dr.kernelModules.size} mod" else "0 mod",
            enabled = dr.kernelModules.isNotEmpty(),
            searchKeywords = "modules ko lsmod kernel driver",
            onClick = {
                val items = dr.kernelModules.map { DetailSheetItem(it.name, it.detail, it.busAddress, mono = true) }
                onOpenSheet(DetailSheetPayload("Kernel Modules (.ko)", "/proc/modules", true, items))
            }
        ),
        DrillItemSpec(
            key = "sys_exp_modprops",
            title = "Module system.prop Overrides",
            subtitle = if (sys.modulePropOverrides.isNotEmpty()) "Properti yang diubah oleh modul root aktif (nilai pribadi disensor)" else "Tidak ada override system.prop terdeteksi",
            trailingText = if (sys.modulePropOverrides.isNotEmpty()) "${sys.modulePropOverrides.size} prop" else "0",
            enabled = sys.modulePropOverrides.isNotEmpty(),
            searchKeywords = "system.prop override magisk ksu apatch modul",
            onClick = {
                val masked = sys.modulePropOverrides.map { item ->
                    val personal = PERSONAL_KEY_REGEX.containsMatchIn(item.label)
                    item.copy(
                        value = if (personal) "••••••••" else item.value,
                        tag = if (state.privacyShield) "Modul Root" else item.tag
                    )
                }
                onOpenSheet(DetailSheetPayload("Module system.prop Overrides", "/data/adb/modules/*/system.prop", true, masked))
            }
        ),
        DrillItemSpec(
            key = "sys_exp_props",
            title = "System Properties (getprop)",
            subtitle = if (sys.systemProperties.isNotEmpty()) "Seluruh properti ro.*, persist.*, vendor.* (nilai pribadi disensor)" else "Tidak ada properti terbaca",
            trailingText = if (sys.systemProperties.isNotEmpty()) "${sys.systemProperties.size} prop" else "0",
            enabled = sys.systemProperties.isNotEmpty(),
            searchKeywords = "getprop properti ro persist vendor",
            onClick = {
                val masked = sys.systemProperties.map { item ->
                    item.copy(value = sanitizePropValue(item.label, item.value))
                }
                onOpenSheet(DetailSheetPayload("System Properties (getprop)", "Seluruh properti sistem terbaca (serial/IMEI/IMSI/ICCID disensor)", true, masked))
            }
        ),
        DrillItemSpec(
            key = "sys_exp_feat",
            title = "System Features (PackageManager)",
            subtitle = if (sys.systemFeatures.isNotEmpty()) "Daftar fitur android.hardware.* & android.software.*" else "Tidak ada daftar fitur tersedia",
            trailingText = if (sys.systemFeatures.isNotEmpty()) "${sys.systemFeatures.size} fitur" else "0",
            enabled = sys.systemFeatures.isNotEmpty(),
            searchKeywords = "features android hardware software",
            onClick = { onOpenSheet(DetailSheetPayload("System Features", "PackageManager.getSystemAvailableFeatures()", true, sys.systemFeatures)) }
        )
    )
    emitted = renderDrillGroup(
        keyPrefix = "sys_exp",
        sectionTitle = "Inspeksi Kernel & Properti Sistem",
        itemsList = kernelDrills,
        query = state.searchQuery
    ) || emitted

    // Runtime & Ekosistem Android (tzdata/fonts split; BusyBox moved to bottom!)
    val runtimeEntries = buildList {
        add(SpecEntry("Java VM (ART)", sys.javaVm))
        add(SpecEntry("Google Play Services", sys.gmsVersion))
        add(SpecEntry("Android System WebView", sys.webviewVersion))
        add(SpecEntry("Google Play System & APEX", sys.mainlineAndApex))
        add(SpecEntry("SSL / Crypto Provider", sys.sslVersion))
        addAll(unpackTzdataAndFonts(sys.tzdataAndFonts))
        add(SpecEntry("BusyBox", sys.busyboxInfo, mono = true))
    }
    emitted = renderSpecGroup(
        keyPrefix = "sys_runtime",
        sectionTitle = "Runtime & Ekosistem Android",
        entries = runtimeEntries,
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    if (!emitted && q.isEmpty()) {
        renderEmptyTabCard(
            key = "sys_empty",
            title = "Data sistem belum tersedia",
            message = "Tekan Segarkan di atas atau pastikan perangkat mengizinkan pembacaan informasi sistem."
        )
    }
    return emitted
}

// ── TAB 3: SoC & GPU (NO DUPLICATE PMIC; COOLING & REGULATORS MOVED TO TAB 6) ──

internal fun LazyListScope.socGpuTabItems(
    state: DeviceInfoUiState,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onCopied: (String) -> Unit
): Boolean {
    val sg = state.socGpu
    val id = state.identity
    val m = state.memory
    val cpuPsi = extractPsiSection(m.psiSummary, "CPU")
    val (nnapiStr, openClStr) = splitNnapiOpenCl(sg.nnapiAndOpenCl)
    var emitted = false

    val socBaseEntries = buildList {
        add(SpecEntry("Chipset / SoC", sg.socName))
        add(SpecEntry("Vendor SoC", sg.socVendor))
        add(SpecEntry("Platform Board", sg.boardPlatform))
        if (sg.cpuCoresTotal > 0) add(SpecEntry("Total Core CPU", "${sg.cpuCoresTotal} Core"))
        if (id.socGroundTruth.isNotBlank()) {
            val note = if (id.isSpoofed) {
                "Terdeteksi spoofer — dikunci ke hardware asli ${id.socGroundTruth}"
            } else {
                "Terverifikasi anti-spoof dari kernel (${id.socGroundTruth})"
            }
            add(
                SpecEntry(
                    label = "Verifikasi Anti-Spoof",
                    value = note,
                    isDanger = id.isSpoofed,
                    badgeText = if (id.isSpoofed) "Waspada" else "Aman",
                    badgeTone = if (id.isSpoofed) StatusTone.WARN else StatusTone.SAFE
                )
            )
        }
        if (cpuPsi.isNotBlank()) {
            add(
                SpecEntry(
                    label = "CPU Pressure (PSI)",
                    value = cpuPsi,
                    mono = true,
                    hint = "Persentase waktu tugas menunggu giliran inti CPU."
                )
            )
        }
        if (id.chipDieId.isNotBlank() && id.chipDieId != "—") {
            add(SpecEntry("SoC Chip Die ID", id.chipDieId, mono = true, sensitive = true))
        }
    }
    emitted = renderSpecGroup(
        keyPrefix = "soc_base",
        sectionTitle = "Arsitektur Silikon & CPU",
        entries = socBaseEntries,
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    // CPU Clusters (Kecepatan & Core) placed RIGHT above BogoMIPS / CPU Idle / ISA Extensions!
    val clusterDrills = buildList {
        sg.clusters.forEachIndexed { i, cl ->
            val voltPreview = cl.steps.firstOrNull()?.voltageMv?.takeIf { it != "—" }?.let { " · Max $it" }.orEmpty()
            add(
                DrillItemSpec(
                    key = "soc_cluster_$i",
                    title = cl.name,
                    subtitle = "${cl.coreArchitecture} · ${cl.minMhz}–${cl.maxMhz} MHz$voltPreview · Gov ${cl.governor}",
                    trailingText = "${cl.steps.size} step",
                    enabled = cl.steps.isNotEmpty() || cl.cacheSummary.isNotBlank(),
                    searchKeywords = "cpu opp freq voltase clock ${cl.policyId} ${cl.coreArchitecture}",
                    onClick = {
                        val items = buildList {
                            add(DetailSheetItem("Hierarki Cache", cl.cacheSummary))
                            add(DetailSheetItem("Sumber Voltase OPP", cl.voltageSource, mono = true))
                            add(DetailSheetItem("Affected CPUs & Governor", "Core ${cl.affectedCpus} · ${cl.governor}"))
                            cl.steps.forEachIndexed { idx, s ->
                                val lbl = if (s.voltageMv != "—") "${s.freqMhz} MHz  —  ${s.voltageMv}" else "${s.freqMhz} MHz"
                                add(
                                    DetailSheetItem(
                                        label = lbl,
                                        value = "Time in state: ${s.timeInStateFormatted} (${s.percent})",
                                        tag = when (idx) {
                                            0 -> "Max"
                                            cl.steps.lastIndex -> "Min"
                                            else -> "OPP #$idx"
                                        },
                                        mono = true
                                    )
                                )
                            }
                        }
                        onOpenSheet(DetailSheetPayload("${cl.name} · OPP & Voltase", "${cl.coreArchitecture} · ${cl.policyId}", false, items))
                    }
                )
            )
        }
        if (sg.cciSteps.isNotEmpty()) {
            add(
                DrillItemSpec(
                    key = "soc_cci_opp",
                    title = "CCI Bus Interconnect OPP",
                    subtitle = "MediaTek Cache Coherent Interconnect",
                    trailingText = "${sg.cciSteps.size} step",
                    searchKeywords = "cci bus opp mediatek voltase",
                    onClick = {
                        onOpenSheet(
                            DetailSheetPayload(
                                title = "CCI Interconnect Step Clocks & Voltase",
                                subtitle = "/proc/cpufreq/MT_CPU_DVFS_CCI/cpufreq_oppidx",
                                searchable = false,
                                items = sg.cciSteps.mapIndexed { idx, s ->
                                    DetailSheetItem("${s.freqMhz} MHz  —  ${s.voltageMv}", "OPP #$idx", mono = true)
                                }
                            )
                        )
                    }
                )
            )
        }
    }
    emitted = renderDrillGroup(
        keyPrefix = "soc_clusters",
        sectionTitle = "CPU Clusters (Kecepatan & Core)",
        sectionHint = "OPP = daftar tingkat kecepatan & tegangan kerja inti prosesor.",
        itemsList = clusterDrills,
        query = state.searchQuery
    ) || emitted

    emitted = renderSpecGroup(
        keyPrefix = "soc_cpu_meta",
        sectionTitle = "Detail Rendah CPU & Daya Idle",
        entries = listOf(
            SpecEntry(
                label = "BogoMIPS & CPU Revision",
                value = sg.bogomipsAndRev,
                mono = true,
                hint = "BogoMIPS = perkiraan kecepatan dasar loop CPU (bukan skor benchmark nyata)."
            ),
            SpecEntry(
                label = "CPU Idle States (C-States)",
                value = sg.cpuIdleSummary,
                mono = true,
                hint = "C-States = mode tidur hemat daya inti CPU saat sedang idle."
            )
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    emitted = renderChipGroupList(
        keyPrefix = "soc_chips",
        sectionHint = "ABI = arsitektur instruksi aplikasi · ISA = ekstensi hardware (mis. NEON/crypto).",
        groups = listOf(
            ChipGroupSpec("soc_abis", "ABI Didukung (Arsitektur Aplikasi)", sg.supportedAbis, accent = true, searchKeywords = "abi arm64 arch"),
            ChipGroupSpec("soc_isa", "ISA Extensions (Ekstensi Instruksi CPU)", sg.isaExtensions, searchKeywords = "isa neon crypto sve cpuinfo")
        ),
        query = state.searchQuery
    ) || emitted

    // GPU & Graphics Stack
    val gl = sg.openGl
    emitted = renderSpecGroup(
        keyPrefix = "gpu_base",
        sectionTitle = "GPU & Graphics Stack",
        entries = listOf(
            SpecEntry("GPU Renderer", gl.renderer.ifBlank { sg.gpuPlatform }),
            SpecEntry("GPU Vendor", gl.vendor),
            SpecEntry("Driver Platform", sg.gpuPlatform),
            SpecEntry("OpenGL ES Version", gl.version),
            SpecEntry("GLSL Version", gl.glslVersion),
            SpecEntry("Vulkan API", sg.vulkan.apiVersion)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    val gpuDrills = listOf(
        DrillItemSpec(
            key = "gpu_drill_opp",
            title = "GPU Step Clocks & Voltase (OPP)",
            subtitle = if (sg.gpuOppSteps.isNotEmpty()) {
                "Rentang ${sg.gpuOppSteps.last().freqMhz}–${sg.gpuOppSteps.first().freqMhz} MHz (${sg.gpuDriverNode})"
            } else "Node tabel OPP GPU tidak diekspos kernel (atau butuh akses root)",
            trailingText = if (sg.gpuOppSteps.isNotEmpty()) "${sg.gpuOppSteps.size} OPP" else "0",
            enabled = sg.gpuOppSteps.isNotEmpty(),
            searchKeywords = "gpu opp clock voltase mhz",
            onClick = {
                onOpenSheet(
                    DetailSheetPayload(
                        title = "GPU Step Clocks & Voltase (OPP)",
                        subtitle = sg.gpuDriverNode,
                        searchable = false,
                        items = sg.gpuOppSteps.map { g ->
                            DetailSheetItem("${g.freqMhz} MHz  —  ${g.voltageMv}", g.extraInfo, "OPP #${g.oppIndex}", mono = true)
                        }
                    )
                )
            }
        ),
        DrillItemSpec(
            key = "gpu_drill_gl",
            title = "OpenGL ES & EGL Extensions",
            subtitle = if (gl.extensions.isNotEmpty() || gl.maxTextureSize.isNotBlank()) "Limits (Max Tex ${gl.maxTextureSize}), Shaders & ekstensi GL_*" else "Tidak tersedia di perangkat ini",
            trailingText = "${gl.extensions.size} ext",
            enabled = gl.extensions.isNotEmpty() || gl.maxTextureSize.isNotBlank(),
            searchKeywords = "opengl egl extension shader texture",
            onClick = {
                val items = buildList {
                    add(DetailSheetItem("GL_MAX_TEXTURE_SIZE", gl.maxTextureSize, "Limit", mono = true))
                    add(DetailSheetItem("GL_MAX_3D_TEXTURE_SIZE", gl.max3dTextureSize, "Limit", mono = true))
                    add(DetailSheetItem("GL_MAX_VIEWPORT_DIMS", gl.maxViewportDims, "Limit", mono = true))
                    add(DetailSheetItem("GL_MAX_VERTEX_ATTRIBS / TEX_UNITS", "${gl.maxVertexAttribs} / ${gl.maxTextureUnits}", "Limit", mono = true))
                    add(DetailSheetItem("EGL Version / Vendor", "${gl.eglVersion} · ${gl.eglVendor}", "EGL"))
                    if (gl.capabilities.isNotEmpty()) {
                        add(DetailSheetItem("Kapabilitas Grafis", gl.capabilities.joinToString(", "), "Caps"))
                    }
                    gl.extensions.forEach { ext -> add(DetailSheetItem(ext, "", "EXT", mono = true)) }
                }
                onOpenSheet(DetailSheetPayload("OpenGL ES & EGL Capabilities", "${gl.renderer} · ${gl.extensions.size} ekstensi", true, items))
            }
        ),
        DrillItemSpec(
            key = "gpu_drill_vk",
            title = "Vulkan Capabilities & Driver",
            subtitle = if (sg.vulkan.supported || sg.vulkan.driverHints.isNotEmpty()) "${sg.vulkan.apiVersion} · ${sg.vulkan.hardwareLevel} · dEQP ${sg.vulkan.deqpLevel}" else "Vulkan tidak dilaporkan perangkat ini",
            trailingText = if (sg.vulkan.driverHints.isNotEmpty()) "${sg.vulkan.driverHints.size} info" else "0",
            enabled = sg.vulkan.driverHints.isNotEmpty(),
            searchKeywords = "vulkan deqp driver api",
            onClick = {
                onOpenSheet(DetailSheetPayload("Vulkan Capabilities", "${sg.vulkan.apiVersion} (${sg.vulkan.hardwareLevel})", true, sg.vulkan.driverHints))
            }
        )
    )
    emitted = renderDrillGroup(
        keyPrefix = "gpu_drill",
        sectionTitle = "Detail OPP GPU & Ekstensi Grafis",
        itemsList = gpuDrills,
        query = state.searchQuery
    ) || emitted

    // NPU / DSP / AI Runtime (NNAPI & OpenCL split into 2 rows!)
    emitted = renderSpecGroup(
        keyPrefix = "soc_ai",
        sectionTitle = "NPU, DSP & AI Runtime",
        entries = listOf(
            SpecEntry("NPU / APU / DSP Hardware", sg.npuDspHardware),
            SpecEntry("AI Runtime (NNAPI)", nnapiStr),
            SpecEntry("OpenCL", openClStr)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    if (!emitted && state.searchQuery.isBlank()) {
        renderEmptyTabCard(
            key = "soc_empty",
            title = "Data SoC & GPU belum tersedia",
            message = "Tekan Segarkan di atas untuk membaca ulang arsitektur chipset dan grafis."
        )
    }
    return emitted
}

// ── TAB 4: RAM & MEMORI (PURE DRAM, ZRAM, VM TUNING, PSI, /proc/meminfo) ──

internal fun LazyListScope.memoryTabItems(
    state: DeviceInfoUiState,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onCopied: (String) -> Unit
): Boolean {
    val m = state.memory
    val memPsi = extractPsiSection(m.psiSummary, "MEMORY")
    val q = state.searchQuery.trim()
    var emitted = false

    val usableBytes = parseReadableBytes(m.usableRamReadable) ?: parseReadableBytes(m.totalRamReadable)
    val availBytes = parseReadableBytes(m.availableRamReadable)
    if (q.isEmpty() && usableBytes != null && availBytes != null && usableBytes > 0.0) {
        val usedBytes = (usableBytes - availBytes).coerceAtLeast(0.0)
        val frac = (usedBytes / usableBytes).toFloat()
        val usedGbStr = String.format(Locale.getDefault(), "%.2f GB", usedBytes / 1_073_741_824.0)
        emitted = true
        item(key = "mem_usage_bar") {
            Spacer(Modifier.height(6.dp))
            UsageMeterCard(
                title = "Penggunaan RAM Saat Ini",
                usedLabel = usedGbStr,
                totalLabel = m.usableRamReadable.ifBlank { m.totalRamReadable },
                freeLabel = m.availableRamReadable,
                fraction = frac
            )
        }
    }

    emitted = renderSpecGroup(
        keyPrefix = "mem_dram",
        sectionTitle = "Kapasitas & Chip DRAM",
        entries = listOf(
            SpecEntry("Total RAM (Kernel)", m.totalRamReadable),
            SpecEntry(
                label = "Usable RAM (OS)",
                value = m.usableRamReadable,
                hint = "Sebagian RAM dicadangkan GPU & modem."
            ),
            SpecEntry("RAM Tersedia", m.availableRamReadable),
            SpecEntry("Info Chip DRAM", m.dramTypeInfo),
            SpecEntry("Node Probe DRAM", m.dramProbeNode, mono = true)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    val vmEntries = buildList {
        add(SpecEntry("ZRAM Disksize", m.zramDisksize))
        add(SpecEntry("Algoritma ZRAM", m.zramAlgorithm))
        add(SpecEntry("Rasio Kompresi ZRAM", m.zramCompressionRatio))
        add(
            SpecEntry(
                label = "Agresivitas ZRAM (swappiness)",
                value = m.swappiness,
                hint = "Nilai tinggi = kernel lebih agresif memakai ZRAM/swap."
            )
        )
        addAll(unpackVmTuning(m.vmTuningSummary))
        if (memPsi.isNotBlank()) {
            add(
                SpecEntry(
                    label = "Memory Pressure (PSI)",
                    value = memPsi,
                    mono = true,
                    hint = "Persentase waktu sistem menunggu memori tersedia."
                )
            )
        }
    }
    emitted = renderSpecGroup(
        keyPrefix = "mem_vm",
        sectionTitle = "ZRAM & Virtual Memory",
        sectionHint = "ZRAM mengompres sebagian RAM agar aplikasi tidak cepat tertutup di latar belakang.",
        entries = vmEntries,
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    emitted = renderDrillGroup(
        keyPrefix = "mem_raw",
        sectionTitle = "Statistik Kernel Lengkap",
        itemsList = listOf(
            DrillItemSpec(
                key = "mem_proc_meminfo",
                title = "Detail Penuh /proc/meminfo",
                subtitle = if (m.meminfoRows.isNotEmpty()) "Active, Inactive, Buffers, Cached, Slab, KernelStack, PageTables" else "Tidak dapat membaca /proc/meminfo",
                trailingText = "${m.meminfoRows.size} baris",
                enabled = m.meminfoRows.isNotEmpty(),
                searchKeywords = "meminfo ram slab cached buffers",
                onClick = { onOpenSheet(DetailSheetPayload("/proc/meminfo", "Statistik memori kernel lengkap", true, m.meminfoRows)) }
            )
        ),
        query = state.searchQuery
    ) || emitted

    if (!emitted && state.searchQuery.isBlank()) {
        renderEmptyTabCard(
            key = "mem_empty",
            title = "Data RAM belum tersedia",
            message = "Tekan Segarkan di atas untuk membaca kapasitas dan konfigurasi memori."
        )
    }
    return emitted
}

// ── TAB 5: PENYIMPANAN (INTERNAL FLASH, KESEHATAN, SPEED TEST, SD, PARTISI & MOUNT) ──

internal fun LazyListScope.partitionsTabItems(
    state: DeviceInfoUiState,
    selectedSub: Int,
    onSelectSub: (Int) -> Unit,
    physicalOnly: Boolean,
    onTogglePhysicalOnly: () -> Unit,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onLaunchTest: (HardwareTestType) -> Unit,
    onCopied: (String) -> Unit
): Boolean {
    val m = state.memory
    val pm = state.partitionsMounts
    val q = state.searchQuery.trim()
    val ioPsi = extractPsiSection(m.psiSummary, "IO")
    var emitted = false

    val stTotal = parseReadableBytes(m.storageTotalReadable)
    val stUsed = parseReadableBytes(m.storageUsedReadable)
    if (q.isEmpty() && stTotal != null && stUsed != null && stTotal > 0.0) {
        emitted = true
        item(key = "sto_usage_bar") {
            Spacer(Modifier.height(6.dp))
            UsageMeterCard(
                title = "Penggunaan Penyimpanan (/data)",
                usedLabel = m.storageUsedReadable,
                totalLabel = m.storageTotalReadable,
                freeLabel = m.storageFreeReadable,
                fraction = (stUsed / stTotal).toFloat()
            )
        }
    }

    // Internal Flash (unpacked encryption & locale-grouped inodes + I/O Pressure PSI moved from Tab 4!)
    val flashEntries = buildList {
        add(SpecEntry("Kapasitas Total (/data)", m.storageTotalReadable))
        add(SpecEntry("Terpakai", m.storageUsedReadable))
        add(SpecEntry("Tersedia", m.storageFreeReadable))
        add(SpecEntry("Tipe Interface", m.flashInterface))
        add(SpecEntry("Vendor & Model IC", m.flashVendorModel))
        add(SpecEntry("Flash ID", m.flashId, mono = true))
        add(SpecEntry("SCSI Info", m.scsiInfo))
        add(SpecEntry("I/O Scheduler", m.ioScheduler))
        add(SpecEntry("Read-Ahead Buffer", m.readAheadKb))
        if (ioPsi.isNotBlank()) {
            add(
                SpecEntry(
                    label = "I/O Pressure (PSI)",
                    value = ioPsi,
                    mono = true,
                    hint = "Persentase waktu sistem menunggu baca/tulis penyimpanan."
                )
            )
        }
        val encUnpacked = unpackStorageEncryption(m.storageEncryptionDetail)
        if (encUnpacked.isNotEmpty()) {
            addAll(encUnpacked)
        } else if (state.system.encryptionState.isNotBlank()) {
            add(SpecEntry("Enkripsi", state.system.encryptionState))
        }
        add(
            SpecEntry(
                label = "Inodes (/data)",
                value = formatInodesLocale(m.dataInodesSummary),
                mono = true,
                hint = "Inodes = batas jumlah berkas kecil yang dapat disimpan."
            )
        )
    }
    emitted = renderSpecGroup(
        keyPrefix = "sto_flash",
        sectionTitle = "Internal Flash (UFS / eMMC)",
        entries = flashEntries,
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    // Kesehatan Flash (Pre-EOL FIRST with clear SLC / MLC-TLC hints!)
    val lifeABadge = flashLifeTimeBadge(m.storageLifeA)
    val lifeBBadge = flashLifeTimeBadge(m.storageLifeB)
    val preEolBadge = flashPreEolBadge(m.storagePreEol)
    emitted = renderSpecGroup(
        keyPrefix = "sto_health",
        sectionTitle = "Kesehatan Flash",
        sectionHint = "Estimasi umur pakai chip memori internal (Normal = masih sehat).",
        entries = listOf(
            SpecEntry(
                label = "Pre-EOL Health",
                value = m.storagePreEol,
                badgeText = preEolBadge?.first,
                badgeTone = preEolBadge?.second ?: StatusTone.NEUTRAL,
                hint = "Status umum sisa umur chip flash."
            ),
            SpecEntry(
                label = "LifeTime A (SLC)",
                value = m.storageLifeA,
                badgeText = lifeABadge?.first,
                badgeTone = lifeABadge?.second ?: StatusTone.NEUTRAL,
                hint = "SLC = cache cepat untuk penulisan sementara."
            ),
            SpecEntry(
                label = "LifeTime B (MLC/TLC)",
                value = m.storageLifeB,
                badgeText = lifeBBadge?.first,
                badgeTone = lifeBBadge?.second ?: StatusTone.NEUTRAL,
                hint = "MLC/TLC = area simpan utama data & aplikasi."
            )
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    // Quick Speed Test
    emitted = renderDrillGroup(
        keyPrefix = "sto_bench",
        sectionTitle = "Uji Kecepatan Penyimpanan",
        itemsList = listOf(
            DrillItemSpec(
                key = "sto_speed_test",
                title = "Storage Quick Speed Test (32 MB)",
                subtitle = "Uji Sequential Write & Read dengan interpretasi kelas eMMC / UFS (bisa dibatalkan)",
                trailingText = "Uji",
                searchKeywords = "speed test benchmark read write ufs emmc",
                onClick = { onLaunchTest(HardwareTestType.STORAGE_BENCH) }
            )
        ),
        query = state.searchQuery
    ) || emitted

    // MicroSD Card
    emitted = renderSpecGroup(
        keyPrefix = "sto_sd",
        sectionTitle = "Kartu MicroSD Eksternal",
        entries = listOf(
            SpecEntry("Status & Info Kartu SD", m.externalSdCard)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    // Sub-tabs / Drill-downs: Dynamic super, Partisi Blok, Mount Points
    if (q.isEmpty()) {
        item(key = "part_sub_tabs") {
            M3SectionHeader("Partisi & Mount Points")
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Partisi Blok (${pm.partitions.size})", "Mount Points (${pm.mounts.size})").forEachIndexed { idx, label ->
                        val sel = selectedSub == idx
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .clickable { onSelectSub(idx) },
                            shape = CircleShape,
                            color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (sel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (selectedSub == 0 || q.isNotEmpty()) {
        val superMatches = pm.superBreakdown.filter { matchesQueryTokens(q, it.label, it.value, it.tag, "dynamic super") }
        if (pm.superBreakdown.isNotEmpty() && (q.isEmpty() || superMatches.isNotEmpty())) {
            emitted = true
            item(key = "part_super_breakdown") {
                Spacer(Modifier.height(4.dp))
                M3DrillDownRow(
                    title = "Dynamic super Breakdown",
                    subtitle = "Alokasi ruang partisi dinamis (system, vendor, product, odm)",
                    trailingText = "${pm.superBreakdown.size} entri",
                    position = M3GroupPosition.SINGLE,
                    onClick = {
                        onOpenSheet(DetailSheetPayload("Dynamic super Breakdown", "lpdump / /dev/block/mapper/*", true, pm.superBreakdown))
                    }
                )
            }
        }
        val parts = pm.partitions.filter { pt -> matchesQueryTokens(q, pt.name, pt.blockDevice, pt.byNamePath, "partisi block") }
        if (parts.isNotEmpty()) {
            emitted = true
            item(key = "part_hdr") { M3SectionHeader("Partisi Blok (/proc/partitions & by-name)") }
            items(parts.size, key = { i -> "part_row_$i" }) { i ->
                val pt = parts[i]
                val subtitle = buildString {
                    append(pt.blockDevice)
                    if (pt.byNamePath.isNotBlank()) append("\n${pt.byNamePath}")
                }
                M3AtomicSpecRow(
                    label = "${pt.name} · ${pt.sizeReadable}",
                    value = subtitle,
                    position = positionForIndex(i, parts.size),
                    mono = true,
                    forceStacked = true,
                    onCopied = onCopied
                )
            }
        } else if (q.isEmpty() && pm.partitions.isEmpty()) {
            renderEmptyTabCard(
                key = "part_empty_nonroot",
                title = "Daftar partisi dibatasi",
                message = "Sistem membatasi pembacaan /proc/partitions pada mode non-root."
            )
        }
    }

    if (selectedSub == 1 || q.isNotEmpty()) {
        val mounts = pm.mounts.filter { mt ->
            (q.isNotEmpty() || !physicalOnly || mt.isPhysical) &&
                matchesQueryTokens(q, mt.mountPoint, mt.fsType, mt.flags, mt.source, "mount")
        }
        if (q.isEmpty()) {
            item(key = "mount_filter_row") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Daftar Mount (/proc/mounts)",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FilterChip(
                        selected = physicalOnly,
                        onClick = onTogglePhysicalOnly,
                        label = { Text(if (physicalOnly) "Partisi Fisik" else "Semua Mount", fontSize = 12.sp) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }
        if (mounts.isNotEmpty()) {
            emitted = true
            items(mounts.size, key = { i -> "mount_row_$i" }) { i ->
                val mt = mounts[i]
                val flagSummary = summarizeMountFlags(mt.accessMode, mt.flags)
                M3DrillDownRow(
                    title = "${mt.mountPoint} · ${mt.fsType.uppercase(Locale.ROOT)} (${mt.accessMode})",
                    subtitle = "${mt.source}\n$flagSummary",
                    trailingText = "Flags",
                    position = positionForIndex(i, mounts.size),
                    onClick = {
                        val rawFlags = mt.flags.split(",").filter { it.isNotBlank() }.map { f ->
                            DetailSheetItem(label = f.trim(), value = "", mono = true)
                        }
                        onOpenSheet(
                            DetailSheetPayload(
                                title = "Mount ${mt.mountPoint}",
                                subtitle = "${mt.source} (${mt.fsType})",
                                searchable = true,
                                items = listOf(
                                    DetailSheetItem("Source", mt.source, mono = true),
                                    DetailSheetItem("Filesystem", mt.fsType, mt.accessMode)
                                ) + rawFlags
                            )
                        )
                    }
                )
            }
        } else if (q.isEmpty()) {
            renderEmptyTabCard(
                key = "mount_empty",
                title = "Tidak ada mount point ditampilkan",
                message = "Coba ubah filter ke Semua Mount atau pastikan akses pembacaan /proc/mounts tersedia."
            )
        }
    }
    return emitted
}

// ── TAB 6: BATERAI & TERMAL (LIVE TELEMETRY, STANDBY, POWER HW, THERMAL & COOLING) ──

internal fun LazyListScope.batteryTabItems(
    state: DeviceInfoUiState,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onCopied: (String) -> Unit
): Boolean {
    val b = state.battery
    val dr = state.driversHardware
    val sg = state.socGpu
    val csc = state.cameraSensorsConn
    val sys = state.system
    var emitted = false

    // 1. Cohesive Card: Baterai, Pengisian & Standby (Live · 2 dtk clearly scoped to live metrics!)
    val tempBadge = batteryTempBadge(b.tempC)
    val healthBadge = batteryHealthBadge(b.estimatedHealthPct, b.health)
    val (uptimeOnly, deepSleepOnly) = splitUptimeAndDeepSleep(sys.uptimeAndDeepSleep)
    val batEntries = buildList {
        add(SpecEntry("Level & Status", if (b.status.isNotBlank() || b.levelPercent > 0) "${b.levelPercent}% · ${b.status}" else ""))
        add(
            SpecEntry(
                label = "Suhu Baterai",
                value = b.tempC,
                badgeText = tempBadge?.first,
                badgeTone = tempBadge?.second ?: StatusTone.NEUTRAL,
                hint = "Suhu sel baterai (berbeda dari suhu chip/bodi); ideal harian < 38 °C."
            )
        )
        add(SpecEntry("Tegangan Sel", b.voltageMv))
        add(SpecEntry("Arus Saat Ini", b.currentMa))
        add(SpecEntry("Daya Real-Time", b.livePowerWatts))
        add(SpecEntry("Sumber Daya", b.chargeSource))
        add(SpecEntry("Protokol Fast Charging", b.fastChargeProtocol))
        add(SpecEntry("Adaptor VBUS / IBUS", b.vbusIbusReading, mono = true))
        add(
            SpecEntry(
                label = "Kesehatan (API Android)",
                value = b.health,
                badgeText = if (b.estimatedHealthPct.isBlank() || b.estimatedHealthPct == "—") healthBadge?.first else null,
                badgeTone = healthBadge?.second ?: StatusTone.NEUTRAL,
                hint = "Kategori kondisi resmi dari sistem Android."
            )
        )
        add(
            SpecEntry(
                label = "Estimasi Health (Aktual / Desain)",
                value = b.estimatedHealthPct,
                badgeText = healthBadge?.first,
                badgeTone = healthBadge?.second ?: StatusTone.NEUTRAL,
                hint = "Rasio kapasitas penuh aktual dibanding kapasitas desain baru."
            )
        )
        add(SpecEntry("Siklus Pengisian", b.cycleCount))
        add(
            SpecEntry(
                label = "Kapasitas Desain (Kernel)",
                value = b.designCapacityKernel,
                hint = "Dilaporkan langsung oleh driver baterai kernel."
            )
        )
        add(
            SpecEntry(
                label = "Power Profile (Framework)",
                value = b.powerProfileCapacity,
                hint = "Nilai referensi pabrik pada konfigurasi Android."
            )
        )
        add(SpecEntry("Kapasitas Penuh Aktual", b.actualFullCapacity))
        add(SpecEntry("Teknologi Sel", b.technology))
        add(SpecEntry("Uptime (Sejak Boot)", uptimeOnly))
        add(SpecEntry("Deep Sleep", deepSleepOnly, hint = "Persentase waktu ponsel tidur hemat daya saat layar mati."))
    }
    emitted = renderSpecGroup(
        keyPrefix = "bat_live",
        sectionTitle = "Baterai, Pengisian & Standby",
        sectionBadge = "Live · 2 dtk",
        sectionHint = "Level, suhu baterai, tegangan & arus diperbarui otomatis tiap 2 detik.",
        entries = batEntries,
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    if (b.topWakelocks.isNotEmpty() || state.searchQuery.isBlank()) {
        emitted = renderDrillGroup(
            keyPrefix = "bat_wake",
            sectionTitle = "",
            itemsList = listOf(
                DrillItemSpec(
                    key = "bat_wake_btn",
                    title = "Top Kernel Wakelocks",
                    subtitle = if (b.topWakelocks.isNotEmpty()) "Aktivitas kernel yang menahan perangkat tetap terjaga" else "Tidak ada wakelock terbaca (butuh akses root/debugfs)",
                    trailingText = if (b.topWakelocks.isNotEmpty()) "${b.topWakelocks.size} top" else "0",
                    enabled = b.topWakelocks.isNotEmpty(),
                    searchKeywords = "wakelock standby baterai boros",
                    onClick = { onOpenSheet(DetailSheetPayload("Top Kernel Wakelocks", "/sys/kernel/debug/wakeup_sources", true, b.topWakelocks)) }
                )
            ),
            query = state.searchQuery
        ) || emitted
    }

    // 2. Cohesive Card: Arsitektur Daya & USB Type-C
    val pmicChips = dr.pmicChip.split(" · ").map { it.trim() }.filter { it.isNotBlank() && it != "—" }
        .ifEmpty { sg.pmicSummary.split(" · ").map { it.trim() }.filter { it.isNotBlank() && it != "—" } }
    val chgChips = dr.chargerChip.split(" · ").map { it.trim() }.filter { it.isNotBlank() && it != "—" }
    val fgChips = dr.fuelGaugeChip.split(" · ").map { it.trim() }.filter { it.isNotBlank() && it != "—" }

    emitted = renderChipGroupList(
        keyPrefix = "bat_pwr_chips",
        sectionTitle = "Arsitektur Daya & USB Type-C",
        groups = listOf(
            ChipGroupSpec("bat_pmic", "PMIC & Sub-PMIC", pmicChips, searchKeywords = "pmic daya power"),
            ChipGroupSpec("bat_chg", "Charger / Charge Pump / PD IC", chgChips, searchKeywords = "charger pd pump fast charge"),
            ChipGroupSpec("bat_fg", "Fuel Gauge IC", fgChips, searchKeywords = "fuel gauge baterai")
        ),
        query = state.searchQuery
    ) || emitted

    emitted = renderSpecGroup(
        keyPrefix = "bat_usbc",
        sectionTitle = "",
        entries = unpackUsbTypeC(dr.usbTypeCPortInfo),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    val pwrDrills = buildList {
        add(
            DrillItemSpec(
                key = "bat_regulators",
                title = "Voltage Regulator Rails",
                subtitle = if (sg.regulators.isNotEmpty()) "Status & tegangan rail /sys/class/regulator/*" else "Tidak diekspos kernel / butuh akses root",
                trailingText = "${sg.regulators.size} rail",
                enabled = sg.regulators.isNotEmpty(),
                searchKeywords = "voltage regulator rail pmic voltase",
                onClick = { onOpenSheet(DetailSheetPayload("Voltage Regulators", "/sys/class/regulator/regulator.*", true, sg.regulators)) }
            )
        )
        b.powerSupplyNodes.forEachIndexed { i, node ->
            add(
                DrillItemSpec(
                    key = "bat_psu_$i",
                    title = "power_supply / ${node.name}",
                    subtitle = "/sys/class/power_supply/${node.name}",
                    trailingText = "${node.attributes.size} atribut",
                    enabled = node.attributes.isNotEmpty(),
                    searchKeywords = "power_supply node sysfs ${node.name}",
                    onClick = { onOpenSheet(DetailSheetPayload("power_supply/${node.name}", "Seluruh atribut sysfs terbaca", true, node.attributes)) }
                )
            )
        }
    }
    emitted = renderDrillGroup(
        keyPrefix = "bat_pwr_drills",
        sectionTitle = "",
        itemsList = pwrDrills,
        query = state.searchQuery
    ) || emitted

    // 3. Cohesive Card: Termal & Pendinginan (Snapshot time clearly distinguished from Live battery temp!)
    val coloredZones = csc.thermalZones.map { tz ->
        val (tag, _) = thermalZoneTempTone(tz.value)
        tz.copy(tag = tag.ifBlank { tz.tag })
    }
    val hottestSummary = csc.thermalZones.mapNotNull { tz ->
        val num = Regex("""-?\d+(?:[.,]\d+)?""").find(tz.value)?.value?.replace(',', '.')?.toFloatOrNull()
        if (num != null && num in -10f..130f) tz to num else null
    }.maxByOrNull { it.second }
    val hottestBadge = hottestSummary?.let { thermalZoneTempTone(it.first.value) }

    if (hottestSummary != null) {
        emitted = renderSpecGroup(
            keyPrefix = "bat_therm_peak",
            sectionTitle = "Termal & Pendinginan",
            sectionBadge = "Snapshot",
            sectionHint = "Suhu chip/bodi saat pemindaian (berbeda dari suhu baterai live). <45 °C Aman · 45–65 °C Waspada · >65 °C Panas.",
            entries = listOf(
                SpecEntry(
                    label = "Titik Terpanas (Saat Pemindaian)",
                    value = "${hottestSummary.first.label}: ${hottestSummary.first.value}",
                    badgeText = hottestBadge?.first?.takeIf { it.isNotBlank() },
                    badgeTone = hottestBadge?.second ?: StatusTone.NEUTRAL
                )
            ),
            query = state.searchQuery,
            privacyShield = state.privacyShield,
            onCopied = onCopied
        ) || emitted
    }

    emitted = renderDrillGroup(
        keyPrefix = "bat_therm_drills",
        sectionTitle = if (hottestSummary == null) "Termal & Pendinginan" else "",
        itemsList = listOf(
            DrillItemSpec(
                key = "bat_tz_btn",
                title = "Thermal Zones Kernel",
                subtitle = if (coloredZones.isNotEmpty()) "Seluruh sensor suhu chip/bodi /sys/class/thermal/thermal_zone*" else "Tidak ada sensor thermal zone terbaca",
                trailingText = "${coloredZones.size} zona",
                enabled = coloredZones.isNotEmpty(),
                searchKeywords = "thermal zone suhu panas temperatur chip bodi",
                onClick = { onOpenSheet(DetailSheetPayload("Thermal Zones Kernel", "/sys/class/thermal/thermal_zone*", true, coloredZones)) }
            ),
            DrillItemSpec(
                key = "bat_cool_btn",
                title = "Cooling Devices Kernel",
                subtitle = if (sg.coolingDevices.isNotEmpty()) "Aktuator pembatas termal CPU, GPU, Charger & Backlight" else "Tidak diekspos kernel / butuh akses root",
                trailingText = "${sg.coolingDevices.size} dev",
                enabled = sg.coolingDevices.isNotEmpty(),
                searchKeywords = "cooling device thermal throttle",
                onClick = { onOpenSheet(DetailSheetPayload("Cooling Devices Kernel", "/sys/class/thermal/cooling_device*", true, sg.coolingDevices)) }
            )
        ),
        query = state.searchQuery
    ) || emitted

    if (!emitted && state.searchQuery.isBlank()) {
        renderEmptyTabCard(
            key = "bat_empty",
            title = "Data baterai belum tersedia",
            message = "Tekan Segarkan di atas untuk membaca telemetri daya dan suhu."
        )
    }
    return emitted
}

// ── TAB 7: LAYAR, AUDIO & MEDIA (+ TOUCH IC, BT AUDIO CODECS, PHYSICAL TESTS) ──

internal fun LazyListScope.displayMediaTabItems(
    state: DeviceInfoUiState,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onLaunchTest: (HardwareTestType) -> Unit,
    onCopied: (String) -> Unit
): Boolean {
    val dm = state.displayMedia
    val dr = state.driversHardware
    val cn = state.cameraSensorsConn.connectivity
    var emitted = false

    // Headline display specs FIRST, driver nodes & HWC last!
    emitted = renderSpecGroup(
        keyPrefix = "disp_lcm",
        sectionTitle = "Layar & Panel",
        entries = listOf(
            SpecEntry("Resolusi Fisik", dm.resolutionPx),
            SpecEntry("Refresh Rate Aktif", dm.currentRefreshHz),
            SpecEntry("Diagonal & Dimensi", dm.diagonalAndMm),
            SpecEntry("Rasio Layar", dm.aspectRatio),
            SpecEntry("Resolusi Logis", dm.resolutionDp),
            SpecEntry("Density", dm.densityInfo),
            SpecEntry("Display Cutout", dm.cutoutInfo),
            SpecEntry("Luminance HDR", dm.luminanceRange),
            SpecEntry("Panel & Driver LCM", dm.panelName, hint = "LCM = panel layar LCD/OLED."),
            SpecEntry("Touchscreen IC", dr.touchChip),
            SpecEntry("Kecerahan Backlight (Raw)", dm.backlightAndColorMode, mono = true),
            SpecEntry("Display Pipeline (HWC)", dm.displayPipelineHwc),
            SpecEntry("Node Sumber Panel", dm.panelNode, mono = true),
            SpecEntry("Node Driver Touch", dr.touchNode, mono = true)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    emitted = renderChipGroupList(
        keyPrefix = "disp_chips",
        groups = listOf(
            ChipGroupSpec("disp_rr_chips", "Mode Refresh Rate Didukung", dm.supportedRefreshChips, accent = true, searchKeywords = "refresh rate hz"),
            ChipGroupSpec("disp_hdr_chips", "HDR & Wide Color Gamut", dm.hdrAndColorChips, searchKeywords = "hdr color gamut dci p3")
        ),
        query = state.searchQuery
    ) || emitted

    // Audio Hardware Latency unpacked; ALSA Sound Card below user-facing rows!
    val (audLatRows, audLatChips) = unpackAudioHardwareLatency(dm.audioHardwareLatency)
    val audioEntries = buildList {
        addAll(audLatRows)
        add(SpecEntry("Audio PA / Smart Amp", dr.audioAmpChip))
        add(SpecEntry("Sound Card ALSA", dm.soundCard.ifBlank { dr.audioSoundCard }))
    }
    emitted = renderSpecGroup(
        keyPrefix = "disp_audio",
        sectionTitle = "Audio & Speaker",
        entries = audioEntries,
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    emitted = renderChipGroupList(
        keyPrefix = "disp_aud_chips",
        groups = listOf(
            ChipGroupSpec("disp_aud_lat_feats", "Fitur Latensi Audio", audLatChips, accent = true, searchKeywords = "low latency pro audio"),
            ChipGroupSpec("disp_aud_routes", "Audio Output Routes", dm.audioOutputRoutes, searchKeywords = "audio route speaker bluetooth usb"),
            ChipGroupSpec("disp_aud_caps", "Kapabilitas Audio", dm.audioCapabilities, searchKeywords = "audio caps low latency"),
            ChipGroupSpec("disp_bt_codecs", "Bluetooth Audio Codecs", cn.bluetoothAudioCodecs, searchKeywords = "bluetooth codec ldac aptx aac sbc")
        ),
        query = state.searchQuery
    ) || emitted

    val wvBadge = widevineBadge(dm.widevineLevel)
    emitted = renderSpecGroup(
        keyPrefix = "disp_drm",
        sectionTitle = "DRM & Proteksi Streaming",
        entries = listOf(
            SpecEntry(
                label = "Widevine Security Level",
                value = dm.widevineLevel,
                badgeText = wvBadge?.first,
                badgeTone = wvBadge?.second ?: StatusTone.NEUTRAL,
                hint = "L1 = streaming HD/4K resmi (Netflix/Prime); L3 = terbatas kualitas SD."
            ),
            SpecEntry("Widevine Vendor & Versi", dm.widevineVendorVersion),
            SpecEntry("Widevine HDCP", dm.widevineHdcp),
            SpecEntry("Widevine System ID", dm.widevineSystemId, mono = true, sensitive = true),
            SpecEntry("Widevine Device Unique ID", state.identity.widevineDeviceId, mono = true, sensitive = true),
            SpecEntry("ClearKey DRM", dm.clearKeySupported),
            SpecEntry("DRM Lainnya (PlayReady / WisePlay)", dm.extraDrmSupport)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    emitted = renderChipGroupList(
        keyPrefix = "disp_vid_chips",
        sectionTitle = "Video Decode & Media Codecs",
        groups = listOf(
            ChipGroupSpec("disp_vid_matrix", "Hardware Decode Quick Matrix", dm.videoDecodeMatrix, accent = true, searchKeywords = "av1 hevc vp9 avc decode video")
        ),
        query = state.searchQuery
    ) || emitted

    val hwCount = dm.codecs.count { it.isHardware }
    emitted = renderDrillGroup(
        keyPrefix = "disp_codecs",
        sectionTitle = if (dm.videoDecodeMatrix.isEmpty()) "Video Decode & Media Codecs" else "",
        itemsList = listOf(
            DrillItemSpec(
                key = "disp_codecs_btn",
                title = "Daftar Codec Hardware & Software",
                subtitle = if (dm.codecs.isNotEmpty()) "$hwCount Hardware Accelerated · ${dm.codecs.size - hwCount} Software" else "Tidak ada daftar codec tersedia",
                trailingText = "${dm.codecs.size} codec",
                enabled = dm.codecs.isNotEmpty(),
                searchKeywords = "codec mediacodec av1 hevc vp9 avc opus aac",
                onClick = {
                    onOpenSheet(
                        DetailSheetPayload(
                            title = "MediaCodecList (${dm.codecs.size})",
                            subtitle = "Cari AV1, HEVC, AVC, VP9, Opus, AAC",
                            searchable = true,
                            items = dm.codecs.map { c ->
                                val tag = (if (c.isHardware) "HW " else "SW ") + (if (c.isEncoder) "ENC" else "DEC")
                                DetailSheetItem(c.name, "${c.mimeTypes}${if (c.detail.isNotBlank()) " · ${c.detail}" else ""}", tag, mono = true)
                            }
                        )
                    )
                }
            )
        ),
        query = state.searchQuery
    ) || emitted

    // Physical Hardware Test Hub (Layar / Sentuh / Audio / Haptic / Tombol Volume)
    val tests = listOf(
        DrillItemSpec(
            key = "disp_test_pixel",
            title = "Dead Pixel & Keseragaman Warna",
            subtitle = "Layar penuh RGB, Putih, Hitam OLED, Abu-abu 50% & Gradien",
            trailingText = "Mulai",
            searchKeywords = "tes test dead pixel layar warna oled",
            onClick = { onLaunchTest(HardwareTestType.DEAD_PIXEL) }
        ),
        DrillItemSpec(
            key = "disp_test_touch",
            title = "Multi-Touch Tester",
            subtitle = "Uji jumlah jari simultan maksimal & koordinat sentuh real-time",
            trailingText = "Mulai",
            searchKeywords = "tes test multi touch sentuh jari",
            onClick = { onLaunchTest(HardwareTestType.MULTI_TOUCH) }
        ),
        DrillItemSpec(
            key = "disp_test_touch_hz",
            title = "Touch Sampling Rate Tester (Hz)",
            subtitle = "Ukur kecepatan baca sentuhan layar (berbeda dari refresh rate tampilan)",
            trailingText = "Mulai",
            searchKeywords = "tes test touch sampling rate hz sentuh",
            onClick = { onLaunchTest(HardwareTestType.TOUCH_RATE_HZ) }
        ),
        DrillItemSpec(
            key = "disp_test_haptic",
            title = "Tes Haptic & Speaker Stereo",
            subtitle = "Uji pola motor getar & nada 440 Hz kanal Kiri / Stereo / Kanan",
            trailingText = "Mulai",
            searchKeywords = "tes test haptic getar speaker stereo audio",
            onClick = { onLaunchTest(HardwareTestType.HAPTIC_SPEAKER) }
        ),
        DrillItemSpec(
            key = "disp_test_mic_keys",
            title = "Tes Mikrofon (dBFS), Earpiece & Tombol Volume",
            subtitle = "Uji VU meter mikrofon (relatif), speaker telinga 660 Hz & tombol Vol+/Vol-",
            trailingText = "Mulai",
            searchKeywords = "tes test mic mikrofon earpiece tombol volume",
            onClick = { onLaunchTest(HardwareTestType.MIC_EARPIECE_KEYS) }
        )
    )
    emitted = renderDrillGroup(
        keyPrefix = "disp_hw_tests",
        sectionTitle = "Hub Uji Fisik",
        sectionBadge = "Interaktif",
        sectionHint = "Alat uji mandiri untuk layar, sentuhan, speaker, mikrofon, getaran & tombol volume.",
        itemsList = tests,
        query = state.searchQuery
    ) || emitted

    if (!emitted && state.searchQuery.isBlank()) {
        renderEmptyTabCard(
            key = "disp_empty",
            title = "Data layar & media belum tersedia",
            message = "Tekan Segarkan di atas untuk membaca informasi panel, audio, DRM dan codec."
        )
    }
    return emitted
}

// ── TAB 8: KAMERA & SENSOR (SUB-TAB KAMERA + SUB-TAB SENSOR & LOKASI) ──

internal fun LazyListScope.cameraNetTabItems(
    state: DeviceInfoUiState,
    selectedSub: Int,
    onSelectSub: (Int) -> Unit,
    onToggleLiveSensor: (String) -> Unit,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onLaunchTest: (HardwareTestType) -> Unit,
    onCopied: (String) -> Unit
): Boolean {
    val csc = state.cameraSensorsConn
    val cn = csc.connectivity
    val q = state.searchQuery.trim()
    var emitted = false

    if (q.isEmpty()) {
        item(key = "camnet_sub") {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Kamera", "Sensor & Lokasi").forEachIndexed { idx, lbl ->
                        val sel = selectedSub == idx
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .clickable { onSelectSub(idx) },
                            shape = CircleShape,
                            color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                Text(
                                    text = lbl,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (sel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (selectedSub == 0 || q.isNotEmpty()) {
        val camDrills = csc.cameras.mapIndexed { i, cam ->
            val lvlMeaning = cameraLevelMeaning(cam.hardwareLevel)
            val lvlTag = if (lvlMeaning.isNotBlank()) "${cam.hardwareLevel} ($lvlMeaning)" else cam.hardwareLevel
            DrillItemSpec(
                key = "cam_$i",
                title = cam.title,
                subtitle = "${cam.kernelSensorIc} · ${cam.aperture} · ${cam.opticalFormat}\n$lvlTag",
                trailingText = "Detail",
                searchKeywords = "kamera camera2 optik sensor lens ${cam.facing} ${cam.megapixels} ${cam.hardwareLevel}",
                onClick = {
                    val items = buildList {
                        add(DetailSheetItem("Sensor Hardware IC", cam.kernelSensorIc, "Kernel", mono = true))
                        add(DetailSheetItem("Bukaan Lensa (Aperture)", cam.aperture))
                        add(DetailSheetItem("Panjang Fokal", cam.focalLength))
                        add(DetailSheetItem("Ekuivalen 35mm", cam.focal35mm))
                        add(DetailSheetItem("Sudut Pandang (FOV)", cam.fovDegrees))
                        add(DetailSheetItem("Format Optik", cam.opticalFormat))
                        add(DetailSheetItem("Ukuran Fisik Sensor", cam.sensorSizeMm))
                        add(DetailSheetItem("Susunan Piksel", cam.pixelArray, mono = true))
                        add(DetailSheetItem("Ukuran Piksel (Pixel Pitch)", cam.pixelPitchUm))
                        add(DetailSheetItem("Faktor Crop", cam.cropFactor))
                        add(DetailSheetItem("Zoom Digital Maks", cam.maxDigitalZoom))
                        add(DetailSheetItem("Susunan Filter Warna", cam.colorFilter))
                        add(DetailSheetItem("Tingkat Dukungan Camera2", lvlTag))
                        add(DetailSheetItem("Rentang ISO", cam.isoRange, mono = true))
                        add(DetailSheetItem("Rentang Rana (Exposure)", cam.exposureRange, mono = true))
                        add(DetailSheetItem("Stabilisasi Video", cam.videoStabilization))
                        add(DetailSheetItem("Resolusi Video Maks", cam.maxVideoResolution, mono = true))
                        if (cam.photoResolutions.isNotEmpty()) {
                            add(DetailSheetItem("Resolusi Foto (JPEG)", cam.photoResolutions.joinToString("\n"), "${cam.photoResolutions.size} mode", mono = true))
                        }
                        if (cam.rawResolutions.isNotEmpty()) {
                            add(DetailSheetItem("Resolusi RAW / DNG", cam.rawResolutions.joinToString("\n"), "RAW", mono = true))
                        }
                        if (cam.highSpeedVideo.isNotEmpty()) {
                            add(DetailSheetItem("Video Gerak Lambat (Slow-Mo)", cam.highSpeedVideo.joinToString("\n"), "Slow-Mo", mono = true))
                        }
                        add(DetailSheetItem("Rentang FPS Target", cam.fpsRanges, mono = true))
                        if (cam.afModes.isNotEmpty()) {
                            add(DetailSheetItem("Mode Fokus Otomatis (AF)", cam.afModes.joinToString(", ")))
                        }
                        if (cam.capabilities.isNotEmpty()) {
                            add(DetailSheetItem("Kapabilitas", cam.capabilities.joinToString(", ")))
                        }
                    }
                    onOpenSheet(DetailSheetPayload(cam.title, "Spesifikasi lengkap Camera2 & ukuran keluaran", false, items))
                }
            )
        }
        val camEmitted = renderDrillGroup(
            keyPrefix = "cam",
            sectionTitle = "Kamera & Sensor Optik (Camera2 API)",
            sectionHint = "LEVEL_3/FULL = mendukung kontrol manual & RAW (terbaik untuk GCam).",
            itemsList = camDrills,
            query = state.searchQuery
        )
        emitted = camEmitted || emitted
        if (!camEmitted && q.isEmpty() && selectedSub == 0) {
            renderEmptyTabCard(
                key = "cam_empty",
                title = "Data kamera tidak tersedia",
                message = "Tidak ada kamera yang dilaporkan oleh Camera2 API pada perangkat ini."
            )
        }
    }

    if (selectedSub == 1 || q.isNotEmpty()) {
        emitted = renderDrillGroup(
            keyPrefix = "sens_tools",
            sectionTitle = "Orientasi & Lokasi GNSS",
            sectionBadge = "Live",
            itemsList = listOf(
                DrillItemSpec(
                    key = "sens_compass_btn",
                    title = "Kompas Digital & Waterpass",
                    subtitle = "Dial kompas U/T/S/B & waterpass kemiringan dengan kalibrasi nol",
                    trailingText = "Uji",
                    searchKeywords = "kompas compass waterpass inclinometer orientasi",
                    onClick = { onLaunchTest(HardwareTestType.COMPASS_LEVEL) }
                ),
                DrillItemSpec(
                    key = "sens_gnss_live_btn",
                    title = "Uji Satelit GNSS / GPS Live",
                    subtitle = "Pantau satelit terlihat, used-in-fix & kekuatan sinyal (dB-Hz)",
                    trailingText = "Live",
                    searchKeywords = "gnss gps satelit lokasi galileo glonass beidou",
                    onClick = { onLaunchTest(HardwareTestType.GNSS_SATELLITES) }
                )
            ),
            query = state.searchQuery
        ) || emitted

        emitted = renderChipGroupList(
            keyPrefix = "sens_gnss_chips",
            groups = listOf(
                ChipGroupSpec("sens_gnss_feats", "Fitur GNSS / Lokasi", cn.gnssFeatures, searchKeywords = "gnss gps dual frequency lokasi")
            ),
            query = state.searchQuery
        ) || emitted

        val sensors = csc.sensors.filter { s ->
            matchesQueryTokens(q, s.name, s.vendor, s.typeName, "sensor mems")
        }
        if (sensors.isNotEmpty()) {
            emitted = true
            item(key = "sens_hdr") { M3SectionHeader("Sensor MEMS", badge = "Ketuk uji live") }
            items(sensors.size, key = { i -> "sens_${i}_${sensors[i].key}" }) { i ->
                val s = sensors[i]
                val shape = m3RowShape(positionForIndex(i, sensors.size))
                val isLive = state.activeLiveSensorKey == s.key
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 1.dp)
                        .clip(shape)
                        .clickable { onToggleLiveSensor(s.key) },
                    shape = shape,
                    color = if (isLive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f) else MaterialTheme.colorScheme.surfaceContainer,
                    border = if (isLive) BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary) else null
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = s.name,
                                fontSize = 14.sp,
                                fontWeight = if (isLive) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isLive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isLive) {
                                    state.activeLiveSensorReading
                                } else {
                                    val wakeTag = if (s.isWakeUp) " · Wake-up" else ""
                                    "${s.vendor} · ${s.reportingMode}$wakeTag · ${s.powerMa}\nRes ${s.resolution} · Max ${s.maxRange} · Delay ${s.delayRange}"
                                },
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                fontFamily = if (isLive) FontFamily.Monospace else FontFamily.Default,
                                color = if (isLive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = if (isLive) "Hentikan" else "Uji Live",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isLive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        } else if (q.isEmpty() && selectedSub == 1) {
            renderEmptyTabCard(
                key = "sens_empty",
                title = "Sensor MEMS tidak tersedia",
                message = "Tidak ada sensor hardware yang dilaporkan SensorManager."
            )
        }
    }
    return emitted
}

// ── TAB 9: KONEKTIVITAS & HARDWARE (WI-FI, SELULER, BT/NFC/UWB/IR, BUS & PERIPHERALS) ──

internal fun LazyListScope.driversTabItems(
    state: DeviceInfoUiState,
    onFetchPublicIp: () -> Unit,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onCopied: (String) -> Unit,
    onSelectTab: ((DeviceInfoTab) -> Unit)? = null
): Boolean {
    val dr = state.driversHardware
    val cn = state.cameraSensorsConn.connectivity
    val id = state.identity
    val sys = state.system
    val (_, tcpOnly) = splitSchedulerAndTcp(sys.schedulerAndTcp)
    val q = state.searchQuery.trim()
    var emitted = false

    // Wi-Fi & Jaringan Lokal (Gateway & DNS no longer over-masked; clear hints added!)
    emitted = renderSpecGroup(
        keyPrefix = "conn_wifi",
        sectionTitle = "Wi-Fi & Jaringan Lokal",
        entries = listOf(
            SpecEntry("Status Wi-Fi", cn.wifiStatus),
            SpecEntry("SSID", cn.wifiSsid, sensitive = true, hint = "Nama jaringan Wi-Fi yang terhubung."),
            SpecEntry("BSSID", cn.wifiBssid, mono = true, sensitive = true, hint = "Alamat MAC router Wi-Fi."),
            SpecEntry("Standar Wi-Fi", cn.wifiStandard),
            SpecEntry("Link Speed", cn.wifiLinkSpeed),
            SpecEntry("Channel & Frekuensi", cn.wifiChannelDetail),
            SpecEntry("Kekuatan Sinyal", cn.wifiRssi, hint = "RSSI — makin mendekati 0 dBm makin kuat."),
            SpecEntry("IPv4 Lokal", cn.wifiIpV4, mono = true, sensitive = true),
            SpecEntry("IPv6", cn.wifiIpV6, mono = true, sensitive = true),
            SpecEntry("Gateway", cn.wifiGateway, mono = true),
            SpecEntry("DNS Server", cn.wifiDns, mono = true),
            SpecEntry("MAC Address Wi-Fi", cn.wifiMac, mono = true, sensitive = true),
            SpecEntry("Status VPN", cn.wifiVpnStatus),
            SpecEntry("TCP Congestion", tcpOnly, mono = true, hint = "Algoritma aliran data jaringan kernel.")
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    val showWanIp = matchesQueryTokens(q, "ip publik wan isp asn jaringan internet", id.publicIpInfo)
    if (showWanIp) {
        emitted = true
        item(key = "conn_wan_ip") {
            Spacer(Modifier.height(4.dp))
            if (id.publicIpInfo.isNotBlank()) {
                M3AtomicSpecRow(
                    label = "IP Publik (WAN) & ISP",
                    value = id.publicIpInfo,
                    position = M3GroupPosition.SINGLE,
                    mono = true,
                    sensitive = true,
                    globalPrivacyShield = state.privacyShield,
                    onCopied = onCopied
                )
            } else {
                M3DrillDownRow(
                    title = "Cek IP Publik (WAN) & ISP / ASN",
                    subtitle = "On-demand (hanya menghubungi ipinfo.io saat ditekan)",
                    trailingText = if (state.isPublicIpLoading) "Menguji..." else "Cek",
                    position = M3GroupPosition.SINGLE,
                    onClick = onFetchPublicIp
                )
            }
        }
    }

    emitted = renderChipGroupList(
        keyPrefix = "conn_wifi_chips",
        groups = listOf(
            ChipGroupSpec("conn_wifi_feats", "Fitur Wi-Fi Didukung", cn.wifiFeatures, searchKeywords = "wifi 5 6 direct aware")
        ),
        query = state.searchQuery
    ) || emitted

    emitted = renderDrillGroup(
        keyPrefix = "conn_net_ifaces",
        sectionTitle = "Interface Jaringan",
        itemsList = listOf(
            DrillItemSpec(
                key = "net_ifaces_btn",
                title = "Network Interfaces (/sys/class/net)",
                subtitle = if (cn.networkInterfaces.isNotEmpty()) "Status interface & total data RX / TX sejak boot" else "Tidak dapat membaca /sys/class/net",
                trailingText = "${cn.networkInterfaces.size} iface",
                enabled = cn.networkInterfaces.isNotEmpty(),
                searchKeywords = "network interface wlan rmnet lo rx tx",
                onClick = { onOpenSheet(DetailSheetPayload("Network Interfaces", "/sys/class/net/*", true, cn.networkInterfaces)) }
            )
        ),
        query = state.searchQuery
    ) || emitted

    // Seluler & SIM (Baseband / Modem moved to bottom; Operator no longer over-masked!)
    emitted = renderSpecGroup(
        keyPrefix = "conn_cell",
        sectionTitle = "Seluler & SIM",
        entries = listOf(
            SpecEntry("SIM & eSIM", cn.simSummary),
            SpecEntry("Operator", cn.cellOperator),
            SpecEntry("Negara ISO", cn.cellCountryIso),
            SpecEntry("Status Data Seluler", cn.cellNetworkType),
            SpecEntry("Teknologi Radio Seluler", cn.cellRadioDetail),
            SpecEntry("VoLTE / VoWiFi (IMS)", cn.volteVowifiStatus),
            SpecEntry("Kekuatan Sinyal Seluler", cn.cellSignalStrength),
            SpecEntry("Baseband / Modem", sys.baseband, mono = true)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    val slotsDisplay = cn.simSlotsDetail.mapIndexed { idx, s -> maskSimSlotText(s, idx, state.privacyShield) }
    emitted = renderChipGroupList(
        keyPrefix = "conn_sim_chips",
        groups = listOf(
            ChipGroupSpec("conn_sim_slots", "Status Slot SIM", slotsDisplay, searchKeywords = "sim dual esim slot")
        ),
        query = state.searchQuery
    ) || emitted

    // Bluetooth, NFC, UWB & IR (WLAN/BT Chip moved below Bluetooth status!)
    emitted = renderSpecGroup(
        keyPrefix = "conn_radio",
        sectionTitle = "Bluetooth, NFC, UWB & IR",
        entries = listOf(
            SpecEntry("Bluetooth", cn.bluetoothState),
            SpecEntry("Bluetooth MAC Address", id.bluetoothMac, mono = true, sensitive = true),
            SpecEntry("WLAN / Bluetooth Chip", dr.wlanBtChip),
            SpecEntry("NFC Controller", dr.nfcChip),
            SpecEntry("Ultra-Wideband (UWB)", if (dr.hasUwb) "Didukung" else "Tidak"),
            SpecEntry("Infrared (IR Blaster)", if (dr.hasIrBlaster) "Didukung" else "Tidak")
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    if (q.isEmpty() && onSelectTab != null) {
        item(key = "conn_bt_audio_link") {
            Spacer(Modifier.height(4.dp))
            M3DrillDownRow(
                title = "Codec Audio Bluetooth",
                subtitle = "Lihat dukungan LDAC, aptX, AAC, SBC & LC3 di tab Layar & Media",
                trailingText = "Buka",
                position = M3GroupPosition.SINGLE,
                onClick = { onSelectTab(DeviceInfoTab.DISPLAY_MEDIA) }
            )
        }
    }

    emitted = renderChipGroupList(
        keyPrefix = "conn_radio_chips",
        groups = listOf(
            ChipGroupSpec("conn_bt_feats", "Fitur Bluetooth LE / 5", cn.bluetoothFeatures, searchKeywords = "bluetooth ble le 5"),
            ChipGroupSpec("conn_nfc_caps", "Kapabilitas NFC & Secure Element", cn.nfcCapabilities, searchKeywords = "nfc hce secure element")
        ),
        query = state.searchQuery
    ) || emitted

    // Perangkat Pendukung & OEM (renamed duplicate "Perangkat Eksternal" wording!)
    emitted = renderSpecGroup(
        keyPrefix = "drv_ext",
        sectionTitle = "Perangkat Pendukung & OEM",
        entries = listOf(
            SpecEntry("Haptic / Vibrator", dr.hapticChip),
            SpecEntry("Real-Time Clock (RTC)", dr.rtcChip, mono = true),
            SpecEntry("Aksesori Input (HID)", dr.externalPeripherals),
            SpecEntry("Info Proyek OEM", dr.oemProjectInfo)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    ) || emitted

    fun busToItems(list: List<BusDeviceEntry>) = list.map {
        DetailSheetItem(label = it.name, value = it.detail, tag = it.busAddress, mono = true)
    }

    // USB Host & Gadget grouped right next to Perangkat USB Tersambung (OTG)!
    val usbChips = dr.usbSummary.split(" · ").map { it.trim() }.filter { it.isNotBlank() && it != "—" }
    emitted = renderChipGroupList(
        keyPrefix = "drv_usb_chips",
        sectionTitle = "USB & OTG",
        groups = listOf(
            ChipGroupSpec("drv_usb_grp", "USB Host & Gadget", usbChips, searchKeywords = "usb otg host gadget")
        ),
        query = state.searchQuery
    ) || emitted

    emitted = renderDrillGroup(
        keyPrefix = "drv_usb_otg",
        sectionTitle = if (usbChips.isEmpty()) "USB & OTG" else "",
        itemsList = listOf(
            DrillItemSpec(
                key = "drv_bus_usb",
                title = "Perangkat USB Tersambung (OTG)",
                subtitle = if (dr.usbConnectedDevices.isEmpty()) "Belum ada perangkat USB eksternal tersambung" else "UsbManager device descriptors",
                trailingText = "${dr.usbConnectedDevices.size} usb",
                enabled = dr.usbConnectedDevices.isNotEmpty(),
                searchKeywords = "usb otg external flashdisk",
                onClick = { onOpenSheet(DetailSheetPayload("USB Connected Devices", "UsbManager / /dev/bus/usb", true, busToItems(dr.usbConnectedDevices))) }
            )
        ),
        query = state.searchQuery,
        collapseUnavailable = false
    ) || emitted

    val busDrills = listOf(
        DrillItemSpec(
            key = "drv_bus_i2c",
            title = "I2C Bus Devices",
            subtitle = if (dr.i2cDevices.isNotEmpty()) "Sensor, kamera, PMIC, audio PA & touch di jalur I2C" else "Tidak terbaca / butuh akses root",
            trailingText = "${dr.i2cDevices.size} dev",
            enabled = dr.i2cDevices.isNotEmpty(),
            searchKeywords = "i2c bus device sensor ic",
            onClick = { onOpenSheet(DetailSheetPayload("I2C Bus Devices", "/sys/bus/i2c/devices/*", true, busToItems(dr.i2cDevices))) }
        ),
        DrillItemSpec(
            key = "drv_bus_spi",
            title = "SPI Bus Devices",
            subtitle = if (dr.spiDevices.isNotEmpty()) "Perangkat jalur SPI di /sys/bus/spi/devices" else "Tidak ada perangkat SPI terbaca",
            trailingText = "${dr.spiDevices.size} dev",
            enabled = dr.spiDevices.isNotEmpty(),
            searchKeywords = "spi bus device",
            onClick = { onOpenSheet(DetailSheetPayload("SPI Bus Devices", "/sys/bus/spi/devices/*", true, busToItems(dr.spiDevices))) }
        ),
        DrillItemSpec(
            key = "drv_bus_iio",
            title = "IIO Sensor & ADC Devices",
            subtitle = if (dr.iioDevices.isNotEmpty()) "Industrial I/O ADC & sensor di /sys/bus/iio/devices" else "Tidak ada perangkat IIO terbaca",
            trailingText = "${dr.iioDevices.size} dev",
            enabled = dr.iioDevices.isNotEmpty(),
            searchKeywords = "iio adc sensor",
            onClick = { onOpenSheet(DetailSheetPayload("IIO Devices", "/sys/bus/iio/devices/*", true, busToItems(dr.iioDevices))) }
        ),
        DrillItemSpec(
            key = "drv_bus_platform",
            title = "Platform Drivers",
            subtitle = if (dr.platformDrivers.isNotEmpty()) "Driver inti SoC di /sys/bus/platform/drivers" else "Tidak dapat membaca /sys/bus/platform/drivers",
            trailingText = "${dr.platformDrivers.size} drv",
            enabled = dr.platformDrivers.isNotEmpty(),
            searchKeywords = "platform driver soc",
            onClick = { onOpenSheet(DetailSheetPayload("Platform Drivers", "/sys/bus/platform/drivers", true, busToItems(dr.platformDrivers))) }
        ),
        DrillItemSpec(
            key = "drv_bus_input",
            title = "Input Devices (/proc/bus/input/devices)",
            subtitle = if (dr.inputDevices.isNotEmpty()) "Touchscreen, tombol fisik, headset jack & HID" else "Tidak terbaca / butuh akses root",
            trailingText = "${dr.inputDevices.size} dev",
            enabled = dr.inputDevices.isNotEmpty(),
            searchKeywords = "input device hid tombol touch",
            onClick = { onOpenSheet(DetailSheetPayload("Input Devices", "/proc/bus/input/devices", true, busToItems(dr.inputDevices))) }
        ),
        DrillItemSpec(
            key = "drv_bus_pcie_sdio",
            title = "PCIe & SDIO Bus Devices",
            subtitle = if (dr.pcieSdioDevices.isNotEmpty()) "Modem 5G / Wi-Fi / peripheral di /sys/bus/pci & /sys/bus/sdio" else "Tidak ada perangkat PCIe/SDIO terbaca",
            trailingText = "${dr.pcieSdioDevices.size} dev",
            enabled = dr.pcieSdioDevices.isNotEmpty(),
            searchKeywords = "pcie sdio modem wifi bus",
            onClick = { onOpenSheet(DetailSheetPayload("PCIe & SDIO Devices", "/sys/bus/pci & /sys/bus/sdio", true, busToItems(dr.pcieSdioDevices))) }
        )
    )
    emitted = renderDrillGroup(
        keyPrefix = "drv_bus",
        sectionTitle = "Jalur Bus Hardware Internal",
        sectionHint = "Daftar jalur komunikasi hardware internal (I2C, SPI, IIO, Platform, PCIe/SDIO).",
        itemsList = busDrills,
        query = state.searchQuery
    ) || emitted

    if (!emitted && q.isEmpty()) {
        renderEmptyTabCard(
            key = "drv_empty",
            title = "Data konektivitas & hardware belum tersedia",
            message = "Tekan Segarkan di atas untuk memuat ulang informasi jaringan dan bus driver."
        )
    }
    return emitted
}
