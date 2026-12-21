package com.noir.lynx.feature.deviceinfo.ui

import android.content.Context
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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.deviceinfo.model.*

internal data class SpecEntry(
    val label: String,
    val value: String,
    val mono: Boolean = false,
    val isDanger: Boolean = false,
    val sensitive: Boolean = false
)

internal fun LazyListScope.renderSpecGroup(
    keyPrefix: String,
    sectionTitle: String,
    entries: List<SpecEntry>,
    query: String,
    privacyShield: Boolean,
    onCopied: (String) -> Unit,
    sectionBadge: String? = null
) {
    val q = query.trim().lowercase()
    val filtered = entries.filter { e ->
        e.value.isNotBlank() && (q.isEmpty() || e.label.lowercase().contains(q) || e.value.lowercase().contains(q))
    }
    if (filtered.isEmpty()) return

    item(key = "${keyPrefix}_hdr") { M3SectionHeader(sectionTitle, badge = sectionBadge) }
    items(filtered.size, key = { i -> "${keyPrefix}_row_$i" }) { i ->
        val e = filtered[i]
        val pos = when {
            filtered.size == 1 -> M3GroupPosition.SINGLE
            i == 0 -> M3GroupPosition.FIRST
            i == filtered.lastIndex -> M3GroupPosition.LAST
            else -> M3GroupPosition.MIDDLE
        }
        M3AtomicSpecRow(
            label = e.label,
            value = e.value,
            position = pos,
            mono = e.mono,
            isDanger = e.isDanger,
            sensitive = e.sensitive,
            globalPrivacyShield = privacyShield,
            onCopied = onCopied
        )
    }
}

// ── TAB 1: IDENTITAS + ON-DEMAND PLAY INTEGRITY POWERHOUSE ──

internal fun LazyListScope.identityTabItems(
    state: DeviceInfoUiState,
    context: Context,
    onSelectTab: (DeviceInfoTab) -> Unit,
    onRunPlayIntegrity: () -> Unit,
    onFetchPublicIp: () -> Unit,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onCopied: (String) -> Unit
) {
    val id = state.identity
    val ig = state.playIntegrity
    val q = state.searchQuery.trim()

    if (id.isSpoofed) {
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
                                    append("\nSumber / Modul: ${id.spoofSuspectModules}")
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
        // Hero Device Card
        item(key = "id_hero") {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Smartphone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = id.model.ifBlank { "Memuat perangkat..." },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = id.socMarketing.ifBlank { id.socGroundTruth },
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Key Attestation & Google CRL Audit Card (STRICTLY ON-DEMAND!)
        item(key = "id_play_integrity_hdr") { M3SectionHeader("Key Attestation & Integritas Perangkat") }
        item(key = "id_play_integrity_card") {
            val semantic = LocalLynxSemanticColors.current
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 1.dp),
                shape = m3RowShape(if (ig.isChecked) M3GroupPosition.FIRST else M3GroupPosition.SINGLE),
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
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = if (ig.isChecked) "Audit KeyStore & Google CRL" else "Audit Keybox & Integritas",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (ig.isChecked) ig.securityLevel else "Tekan tombol untuk cek X.509 Key Attestation, Google CRL (revokasi keybox), & sinyal integritas (anti-limit).",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = onRunPlayIntegrity,
                            enabled = !state.isIntegrityChecking,
                            shape = CircleShape,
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

                    if (ig.isChecked) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                Triple("Keybox / CRL", ig.keyboxState, ig.keyboxLabel),
                                Triple("Root of Trust", ig.rootOfTrustState, ig.rootOfTrustLabel),
                                Triple("Lingkungan", ig.environmentState, ig.environmentLabel)
                            ).forEach { (title, st, label) ->
                                val tint = when (st) {
                                    "PASS" -> semantic.safe
                                    "FAIL" -> semantic.danger
                                    else -> semantic.warn
                                }
                                val icon = when (st) {
                                    "PASS" -> Icons.Default.Check
                                    "FAIL" -> Icons.Default.Close
                                    else -> Icons.Default.Warning
                                }
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = title,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = null,
                                                tint = tint,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = label,
                                                fontSize = 11.5.sp,
                                                lineHeight = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = tint,
                                                maxLines = 2
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Shortcut to official Play Store Check Integrity
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Verdict resmi MEETS_* ada di Play Store",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            TextButton(
                                onClick = {
                                    runCatching {
                                        val intent = context.packageManager.getLaunchIntentForPackage("com.android.vending")
                                        if (intent != null) {
                                            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                            context.startActivity(intent)
                                        }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Buka Play Store", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        if (ig.isChecked) {
            item(key = "id_pi_crl") {
                M3AtomicSpecRow(
                    label = "Google Attestation CRL",
                    value = ig.crlStatus + if (ig.crlRevokedSerial.isNotBlank()) " (${ig.crlRevokedSerial})" else "",
                    position = M3GroupPosition.MIDDLE,
                    mono = true,
                    onCopied = onCopied
                )
            }
            item(key = "id_pi_rot") {
                M3AtomicSpecRow(
                    label = "Root of Trust Hardware",
                    value = "deviceLocked=${ig.deviceLocked ?: "—"} · ${ig.verifiedBootState}",
                    position = M3GroupPosition.MIDDLE,
                    mono = true,
                    onCopied = onCopied
                )
            }
            if (ig.environmentSignals.isNotEmpty()) {
                item(key = "id_pi_signals") {
                    M3ChipGroupRow(
                        label = "Sinyal Lingkungan & Stealth",
                        chips = ig.environmentSignals,
                        position = M3GroupPosition.MIDDLE
                    )
                }
            }
            item(key = "id_pi_forensic") {
                M3DrillDownRow(
                    title = "Forensik Lengkap & Diagnosis Akar Masalah",
                    subtitle = ig.diagnosis,
                    trailingText = "Forensik",
                    position = M3GroupPosition.LAST,
                    onClick = {
                        onOpenSheet(
                            DetailSheetPayload(
                                title = "Forensik Key Attestation & Google CRL",
                                subtitle = "AndroidKeyStore X.509 + android.googleapis.com/attestation/status",
                                searchable = false,
                                items = ig.forensicItems
                            )
                        )
                    }
                )
            }
        }

        // Quick 2x2 Bento Index
        item(key = "id_bento_hdr") { M3SectionHeader("Akses Cepat Kategori") }
        item(key = "id_bento_grid") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    M3BentoQuickTile(
                        icon = Icons.Default.Memory,
                        title = "SoC & GPU",
                        subtitle = "Step Clocks, Voltase OPP & GL/Vulkan",
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 6.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectTab(DeviceInfoTab.SOC_GPU) }
                    )
                    M3BentoQuickTile(
                        icon = Icons.Default.Storage,
                        title = "Partisi & Mount",
                        subtitle = "Tabel /proc/partitions & /proc/mounts",
                        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectTab(DeviceInfoTab.PARTITIONS) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    M3BentoQuickTile(
                        icon = Icons.Default.DeveloperBoard,
                        title = "Drivers & Chip",
                        subtitle = "I2C, SPI, IIO, Platform, USB & IC",
                        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 6.dp),
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectTab(DeviceInfoTab.DRIVERS) }
                    )
                    M3BentoQuickTile(
                        icon = Icons.Default.CameraAlt,
                        title = "Kamera & Koneksi",
                        subtitle = "Camera2 Optik, MEMS Live & Wi-Fi",
                        shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 6.dp, bottomEnd = 20.dp),
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectTab(DeviceInfoTab.CAMERA_NET) }
                    )
                }
            }
        }
    }

    renderSpecGroup(
        keyPrefix = "id_specs",
        sectionTitle = "Identitas & Anti-Spoof Perangkat",
        entries = listOf(
            SpecEntry("Pabrikan", id.manufacturer),
            SpecEntry("Merek", id.brand),
            SpecEntry("Model", id.model),
            SpecEntry("Kode Perangkat", id.deviceCodename),
            SpecEntry("Produk", id.product),
            SpecEntry("Board / Hardware", "${id.board} / ${id.hardware}"),
            SpecEntry("Versi Kernel", id.kernelVersion, mono = true),
            SpecEntry("SoC Ground Truth", id.socGroundTruth),
            SpecEntry("Node Verifikasi Kernel", id.socGroundTruthPath, mono = true),
            SpecEntry("SoC Properti Sistem", id.socReportedProp, isDanger = id.isSpoofed),
            SpecEntry("Rilis Android Awal", id.firstApiLevel),
            SpecEntry("Lingkungan Root", id.rootEnvironment),
            SpecEntry("SELinux Mode", id.selinuxMode),
            SpecEntry("Build Fingerprint", id.buildFingerprint, mono = true)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )

    // Data Pribadi & Identitas Sensitif (Default Ter-blur/Mask · Ketuk untuk Lihat · Tahan untuk Salin)
    renderSpecGroup(
        keyPrefix = "id_sensitive",
        sectionTitle = "Data Pribadi & Identitas",
        sectionBadge = "Ketuk lihat · Tahan salin",
        entries = listOf(
            SpecEntry("IMEI 1", id.imei1, mono = true, sensitive = true),
            SpecEntry("IMEI 2", id.imei2, mono = true, sensitive = true),
            SpecEntry("IMSI", id.imsi, mono = true, sensitive = true),
            SpecEntry("ICCID (Serial SIM)", id.iccid, mono = true, sensitive = true),
            SpecEntry("Nomor Telepon (MSISDN)", id.phoneNumber, mono = true, sensitive = true),
            SpecEntry("Android ID (SSAID)", id.androidIdSsaid, mono = true, sensitive = true),
            SpecEntry("GSF ID (Google Services)", id.gsfIdReal, mono = true, sensitive = true),
            SpecEntry("Hardware Serial", id.hardwareSerial, mono = true, sensitive = true),
            SpecEntry("SoC Chip Die ID", id.chipDieId, mono = true, sensitive = true),
            SpecEntry("Bluetooth MAC Address", id.bluetoothMac, mono = true, sensitive = true),
            SpecEntry("Widevine Device Unique ID", id.widevineDeviceId, mono = true, sensitive = true)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )

    if (q.isEmpty()) {
        item(key = "id_wan_ip_card") {
            Spacer(Modifier.height(6.dp))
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
}

// ── TAB 2: SISTEM (LANGSUNG SETELAH IDENTITAS) ──

internal fun LazyListScope.systemTabItems(
    state: DeviceInfoUiState,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onCopied: (String) -> Unit
) {
    val sys = state.system
    renderSpecGroup(
        keyPrefix = "sys_os",
        sectionTitle = "Sistem Operasi & Firmware",
        entries = listOf(
            SpecEntry("Versi Android", sys.androidVersion),
            SpecEntry("API Level", sys.apiLevel),
            SpecEntry("Security Patch", sys.securityPatch),
            SpecEntry("Build ID", sys.buildId, mono = true),
            SpecEntry("Build Type", sys.buildType),
            SpecEntry("Build Tags", sys.buildTags),
            SpecEntry("Build Incremental", sys.buildIncremental, mono = true),
            SpecEntry("Build Date", sys.buildDate),
            SpecEntry("Baseband / Modem", sys.baseband, mono = true),
            SpecEntry("Bootloader", sys.bootloader, mono = true),
            SpecEntry("Active Slot", sys.activeSlot),
            SpecEntry("Dynamic Partitions", sys.dynamicPartitions),
            SpecEntry("Project Treble", sys.trebleVndk),
            SpecEntry("Enkripsi Storage", sys.encryptionState),
            SpecEntry("Bahasa & Zona Waktu", sys.languageTimezone)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )

    renderSpecGroup(
        keyPrefix = "sys_kernel",
        sectionTitle = "Kernel Linux & Keamanan Boot",
        entries = listOf(
            SpecEntry("Versi Kernel", sys.kernelVersionFull, mono = true),
            SpecEntry("SELinux Mode", sys.selinuxMode),
            SpecEntry("Verified Boot State", sys.verifiedBootState),
            SpecEntry("DM-Verity Mode", sys.dmVerityMode),
            SpecEntry("AVB VBMeta Digest", sys.vbmetaDigest, mono = true),
            SpecEntry("Bootloader & FRP", sys.bootloaderFrpStatus, mono = true),
            SpecEntry("Audit Risiko Debugging", sys.debuggingRiskSummary),
            SpecEntry("Status GKI / KMI", sys.gkiKmiStatus),
            SpecEntry("Page Size Kernel", sys.kernelPageSize),
            SpecEntry("Mitigasi Kernel", sys.kernelMitigations, mono = true),
            SpecEntry("Scheduler & TCP Congestion", sys.schedulerAndTcp, mono = true)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )

    renderSpecGroup(
        keyPrefix = "sys_runtime",
        sectionTitle = "Runtime & Ekosistem Android",
        entries = listOf(
            SpecEntry("BusyBox", sys.busyboxInfo, mono = true),
            SpecEntry("Java VM (ART)", sys.javaVm),
            SpecEntry("Google Play Services", sys.gmsVersion),
            SpecEntry("Android System WebView", sys.webviewVersion),
            SpecEntry("Google Play System & APEX", sys.mainlineAndApex),
            SpecEntry("SSL / Crypto Provider", sys.sslVersion),
            SpecEntry("Sertifikat CA (System / User)", sys.caCertificatesSummary),
            SpecEntry("Uptime & Deep Sleep", sys.uptimeAndDeepSleep),
            SpecEntry("TimeZone DB & Font Sistem", sys.tzdataAndFonts),
            SpecEntry("Rekomendasi Treble / GSI", sys.trebleGsiRecommendation, mono = true)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )

    if (state.searchQuery.isBlank() || "features getprop aplikasi cmdline kernel".contains(state.searchQuery.lowercase())) {
        item(key = "sys_exp_hdr") { M3SectionHeader("Inspektor Sistem & Aplikasi") }
        item(key = "sys_exp_cmdline") {
            val cmdTokens = remember(sys.kernelCmdline) {
                sys.kernelCmdline.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.map { tok ->
                    val eq = tok.indexOf('=')
                    if (eq > 0) {
                        DetailSheetItem(label = tok.substring(0, eq), value = tok.substring(eq + 1), mono = true)
                    } else {
                        DetailSheetItem(label = tok, value = "Flag aktif", mono = true)
                    }
                }
            }
            M3DrillDownRow(
                title = "Kernel Command Line (/proc/cmdline)",
                subtitle = "Parameter boot kernel terpisah 1-per-baris (bisa dicari)",
                trailingText = "${cmdTokens.size} param",
                position = M3GroupPosition.FIRST,
                onClick = {
                    onOpenSheet(DetailSheetPayload("Kernel Command Line", "/proc/cmdline (${cmdTokens.size} parameter)", true, cmdTokens))
                }
            )
        }
        item(key = "sys_exp_feat") {
            M3DrillDownRow(
                title = "System Features (PackageManager)",
                subtitle = "Daftar lengkap fitur android.hardware.* & android.software.*",
                trailingText = "${sys.systemFeatures.size} fitur",
                position = M3GroupPosition.MIDDLE,
                onClick = {
                    onOpenSheet(DetailSheetPayload("System Features", "PackageManager.getSystemAvailableFeatures()", true, sys.systemFeatures))
                }
            )
        }
        item(key = "sys_exp_props") {
            M3DrillDownRow(
                title = "System Properties (getprop)",
                subtitle = "Pencarian seluruh properti ro.*, persist.*, vendor.*",
                trailingText = "${sys.systemProperties.size} prop",
                position = M3GroupPosition.MIDDLE,
                onClick = {
                    onOpenSheet(DetailSheetPayload("System Properties (getprop)", "Seluruh properti sistem terbaca", true, sys.systemProperties))
                }
            )
        }
        item(key = "sys_exp_kconfig") {
            M3DrillDownRow(
                title = "Kernel Config (/proc/config.gz)",
                subtitle = "Fitur kernel aktif (HZ, PREEMPT, LTO, BPF, EROFS, BBR, KSU/SuSFS)",
                trailingText = "${sys.kernelConfigItems.size} cfg",
                position = M3GroupPosition.MIDDLE,
                onClick = {
                    onOpenSheet(DetailSheetPayload("Kernel Config", "/proc/config.gz", true, sys.kernelConfigItems))
                }
            )
        }
        item(key = "sys_exp_modprops") {
            M3DrillDownRow(
                title = "Root Module system.prop Overrides",
                subtitle = "Properti yang sedang dimodifikasi oleh modul Magisk/KSU/APatch",
                trailingText = "${sys.modulePropOverrides.size} prop",
                position = M3GroupPosition.LAST,
                onClick = {
                    onOpenSheet(DetailSheetPayload("Module system.prop Overrides", "/data/adb/modules/*/system.prop", true, sys.modulePropOverrides))
                }
            )
        }
    }
}

// ── TAB 3: SoC & GPU (DENGAN VOLTASE PER STEP CLOCK OPP!) ──

internal fun LazyListScope.socGpuTabItems(
    state: DeviceInfoUiState,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onCopied: (String) -> Unit
) {
    val sg = state.socGpu
    renderSpecGroup(
        keyPrefix = "soc_base",
        sectionTitle = "Arsitektur Silikon & CPU",
        entries = listOf(
            SpecEntry("Chipset / SoC", sg.socName),
            SpecEntry("Vendor SoC", sg.socVendor),
            SpecEntry("Platform Board", sg.boardPlatform),
            SpecEntry("Total Core CPU", "${sg.cpuCoresTotal} Core")
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )
    if (sg.supportedAbis.isNotEmpty()) {
        item(key = "soc_abis") {
            M3ChipGroupRow("ABI Didukung", sg.supportedAbis, M3GroupPosition.SINGLE, accent = true)
        }
    }
    if (sg.isaExtensions.isNotEmpty()) {
        item(key = "soc_isa") {
            Spacer(Modifier.height(4.dp))
            M3ChipGroupRow("ISA Extensions (/proc/cpuinfo)", sg.isaExtensions, M3GroupPosition.SINGLE)
        }
    }

    if (sg.clusters.isNotEmpty()) {
        item(key = "soc_clusters_hdr") { M3SectionHeader("CPU Step Clocks, Voltase OPP & Time-in-State") }
        items(sg.clusters.size, key = { i -> "soc_cluster_$i" }) { i ->
            val cl = sg.clusters[i]
            val totalRows = sg.clusters.size + if (sg.cciSteps.isNotEmpty()) 1 else 0
            val pos = when {
                totalRows == 1 -> M3GroupPosition.SINGLE
                i == 0 -> M3GroupPosition.FIRST
                i == totalRows - 1 -> M3GroupPosition.LAST
                else -> M3GroupPosition.MIDDLE
            }
            val voltPreview = cl.steps.firstOrNull()?.voltageMv?.takeIf { it != "—" }?.let { " · Max $it" }.orEmpty()
            M3DrillDownRow(
                title = cl.name,
                subtitle = "${cl.coreArchitecture} · ${cl.minMhz}–${cl.maxMhz} MHz$voltPreview · Gov ${cl.governor}",
                trailingText = "${cl.steps.size} step",
                position = pos,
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
        }
        if (sg.cciSteps.isNotEmpty()) {
            item(key = "soc_cci_opp") {
                M3DrillDownRow(
                    title = "CCI Bus Interconnect OPP",
                    subtitle = "MediaTek Cache Coherent Interconnect (/proc/cpufreq/MT_CPU_DVFS_CCI)",
                    trailingText = "${sg.cciSteps.size} step",
                    position = M3GroupPosition.LAST,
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
            }
        }
    }

    // GPU + OpenGL + Vulkan
    val gl = sg.openGl
    renderSpecGroup(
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
    )

    item(key = "gpu_drill_hdr") { M3SectionHeader("GPU OPP Voltase & Ekstensi Grafis") }
    item(key = "gpu_drill_opp") {
        val summary = if (sg.gpuOppSteps.isNotEmpty()) {
            "Rentang ${sg.gpuOppSteps.last().freqMhz}–${sg.gpuOppSteps.first().freqMhz} MHz (${sg.gpuDriverNode})"
        } else "Node tabel OPP GPU tidak diekspos kernel"
        M3DrillDownRow(
            title = "GPU Step Clocks & Voltase (OPP)",
            subtitle = summary,
            trailingText = "${sg.gpuOppSteps.size} OPP",
            position = M3GroupPosition.FIRST,
            onClick = {
                onOpenSheet(
                    DetailSheetPayload(
                        title = "GPU Step Clocks & Voltase (OPP)",
                        subtitle = sg.gpuDriverNode,
                        searchable = false,
                        items = sg.gpuOppSteps.map { g ->
                            DetailSheetItem(
                                label = "${g.freqMhz} MHz  —  ${g.voltageMv}",
                                value = g.extraInfo,
                                tag = "OPP #${g.oppIndex}",
                                mono = true
                            )
                        }
                    )
                )
            }
        )
    }
    item(key = "gpu_drill_gl") {
        M3DrillDownRow(
            title = "OpenGL ES & EGL Extensions",
            subtitle = "Limits (Max Tex ${gl.maxTextureSize}), Shaders & seluruh ekstensi GL_*",
            trailingText = "${gl.extensions.size} ext",
            position = M3GroupPosition.MIDDLE,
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
                    gl.extensions.forEach { ext ->
                        add(DetailSheetItem(ext, "", "EXT", mono = true))
                    }
                }
                onOpenSheet(DetailSheetPayload("OpenGL ES & EGL Capabilities", "${gl.renderer} · ${gl.extensions.size} ekstensi", true, items))
            }
        )
    }
    item(key = "gpu_drill_vk") {
        M3DrillDownRow(
            title = "Vulkan Capabilities & Driver",
            subtitle = "${sg.vulkan.apiVersion} · ${sg.vulkan.hardwareLevel} · dEQP ${sg.vulkan.deqpLevel}",
            trailingText = "${sg.vulkan.driverHints.size} info",
            position = M3GroupPosition.LAST,
            onClick = {
                onOpenSheet(DetailSheetPayload("Vulkan Capabilities", "${sg.vulkan.apiVersion} (${sg.vulkan.hardwareLevel})", true, sg.vulkan.driverHints))
            }
        )
    }

    // PMIC, Regulators, NPU/DSP, CPUIdle & Cooling Devices
    item(key = "pmic_hdr") { M3SectionHeader("PMIC, NPU/DSP, CPUIdle & Cooling") }
    item(key = "pmic_summary") {
        M3AtomicSpecRow("Chip PMIC Terdeteksi", sg.pmicSummary, M3GroupPosition.FIRST, onCopied = onCopied)
    }
    item(key = "soc_npu_dsp") {
        M3AtomicSpecRow("NPU / APU / DSP Hardware", sg.npuDspHardware, M3GroupPosition.MIDDLE, onCopied = onCopied)
    }
    item(key = "soc_nnapi_ocl") {
        M3AtomicSpecRow("AI Runtime (NNAPI) & OpenCL", sg.nnapiAndOpenCl, M3GroupPosition.MIDDLE, onCopied = onCopied)
    }
    item(key = "soc_cpuidle") {
        M3AtomicSpecRow("CPU Idle States (C-States)", sg.cpuIdleSummary, M3GroupPosition.MIDDLE, mono = true, onCopied = onCopied)
    }
    item(key = "soc_bogomips") {
        M3AtomicSpecRow("BogoMIPS & CPU Revision", sg.bogomipsAndRev, M3GroupPosition.MIDDLE, mono = true, onCopied = onCopied)
    }
    item(key = "pmic_regs") {
        M3DrillDownRow(
            title = "Voltage Regulator Rails",
            subtitle = "Inspeksi status & tegangan /sys/class/regulator/*",
            trailingText = "${sg.regulators.size} rail",
            position = M3GroupPosition.MIDDLE,
            onClick = {
                onOpenSheet(DetailSheetPayload("Voltage Regulators", "/sys/class/regulator/regulator.*", true, sg.regulators))
            }
        )
    }
    item(key = "soc_cooling_devs") {
        M3DrillDownRow(
            title = "Cooling Devices Kernel",
            subtitle = "Aktuator pembatas termal CPU, GPU, Charger & Backlight",
            trailingText = "${sg.coolingDevices.size} dev",
            position = M3GroupPosition.LAST,
            onClick = {
                onOpenSheet(DetailSheetPayload("Cooling Devices", "/sys/class/thermal/cooling_device*", true, sg.coolingDevices))
            }
        )
    }
}

// ── TAB 4: MEMORI ──

internal fun LazyListScope.memoryTabItems(
    state: DeviceInfoUiState,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onLaunchTest: (HardwareTestType) -> Unit,
    onCopied: (String) -> Unit
) {
    val m = state.memory
    renderSpecGroup(
        keyPrefix = "mem_dram",
        sectionTitle = "DRAM & Virtual Memory",
        entries = listOf(
            SpecEntry("Total RAM (Kernel)", m.totalRamReadable),
            SpecEntry("Usable RAM (OS)", m.usableRamReadable),
            SpecEntry("RAM Tersedia", m.availableRamReadable),
            SpecEntry("Info Chip DRAM", m.dramTypeInfo),
            SpecEntry("Node Probe DRAM", m.dramProbeNode, mono = true),
            SpecEntry("ZRAM Disksize", m.zramDisksize),
            SpecEntry("Algoritma ZRAM", m.zramAlgorithm),
            SpecEntry("Rasio Kompresi ZRAM", m.zramCompressionRatio),
            SpecEntry("vm.swappiness", m.swappiness)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )
    item(key = "mem_proc_meminfo") {
        Spacer(Modifier.height(4.dp))
        M3DrillDownRow(
            title = "Detail Penuh /proc/meminfo",
            subtitle = "Active, Inactive, Buffers, Cached, Slab, KernelStack, PageTables",
            trailingText = "${m.meminfoRows.size} baris",
            position = M3GroupPosition.SINGLE,
            onClick = { onOpenSheet(DetailSheetPayload("/proc/meminfo", "Statistik memori kernel lengkap", true, m.meminfoRows)) }
        )
    }

    renderSpecGroup(
        keyPrefix = "mem_flash",
        sectionTitle = "Penyimpanan Internal (UFS / eMMC)",
        entries = listOf(
            SpecEntry("Kapasitas Total (/data)", m.storageTotalReadable),
            SpecEntry("Terpakai", m.storageUsedReadable),
            SpecEntry("Tersedia", m.storageFreeReadable),
            SpecEntry("Tipe Interface", m.flashInterface),
            SpecEntry("Vendor & Model IC", m.flashVendorModel),
            SpecEntry("Flash ID", m.flashId, mono = true),
            SpecEntry("SCSI Info", m.scsiInfo),
            SpecEntry("I/O Scheduler", m.ioScheduler),
            SpecEntry("Read-Ahead Buffer", m.readAheadKb),
            SpecEntry("Enkripsi & TRIM Storage", m.storageEncryptionDetail),
            SpecEntry("Inodes (/data)", m.dataInodesSummary, mono = true)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )

    renderSpecGroup(
        keyPrefix = "mem_health",
        sectionTitle = "Kesehatan Flash & Performa VM",
        entries = listOf(
            SpecEntry("LifeTime A (SLC)", m.storageLifeA),
            SpecEntry("LifeTime B (MLC/TLC)", m.storageLifeB),
            SpecEntry("Pre-EOL Health", m.storagePreEol),
            SpecEntry("Pressure Stall (PSI)", m.psiSummary, mono = true),
            SpecEntry("VM Tuning Snapshot", m.vmTuningSummary, mono = true)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )

    if (state.searchQuery.isBlank() || "speed benchmark read write ufs emmc".contains(state.searchQuery.lowercase())) {
        item(key = "mem_speed_test") {
            Spacer(Modifier.height(6.dp))
            M3DrillDownRow(
                title = "Storage Quick Speed Test (32 MB)",
                subtitle = "Uji kecepatan nyata Sequential Write (fsync) & Direct Read flash internal",
                trailingText = "Uji",
                position = M3GroupPosition.SINGLE,
                onClick = { onLaunchTest(HardwareTestType.STORAGE_BENCH) }
            )
        }
    }

    renderSpecGroup(
        keyPrefix = "mem_sdcard",
        sectionTitle = "Kartu Memori Eksternal (MicroSD)",
        entries = listOf(
            SpecEntry("Status & Info Kartu SD", m.externalSdCard)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )
}

// ── TAB 5: PARTISI & MOUNT (TAB TERPISAH KHUSUS) ──

internal fun LazyListScope.partitionsTabItems(
    state: DeviceInfoUiState,
    selectedSub: Int,
    onSelectSub: (Int) -> Unit,
    physicalOnly: Boolean,
    onTogglePhysicalOnly: () -> Unit,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onCopied: (String) -> Unit
) {
    val pm = state.partitionsMounts
    val q = state.searchQuery.trim().lowercase()

    if (q.isEmpty()) {
        item(key = "part_sub_tabs") {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Partisi Blok (${pm.partitions.size})", "Mount Points (${pm.mounts.size})").forEachIndexed { idx, label ->
                        val sel = selectedSub == idx
                        Surface(
                            modifier = Modifier.weight(1f).height(38.dp).clip(CircleShape).clickable { onSelectSub(idx) },
                            shape = CircleShape,
                            color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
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
        if (pm.superBreakdown.isNotEmpty() && q.isEmpty()) {
            item(key = "part_super_breakdown") {
                M3DrillDownRow(
                    title = "Dynamic super Partition Breakdown",
                    subtitle = "Alokasi ruang partisi dinamis (system, vendor, product, odm)",
                    trailingText = "${pm.superBreakdown.size} entri",
                    position = M3GroupPosition.SINGLE,
                    onClick = {
                        onOpenSheet(DetailSheetPayload("Dynamic super Breakdown", "lpdump / /dev/block/mapper/*", true, pm.superBreakdown))
                    }
                )
            }
        }
        val parts = pm.partitions.filter { pt ->
            q.isEmpty() || pt.name.lowercase().contains(q) || pt.blockDevice.lowercase().contains(q)
        }
        if (parts.isNotEmpty()) {
            item(key = "part_hdr") { M3SectionHeader("Partisi Blok (/proc/partitions & by-name)") }
            items(parts.size, key = { i -> "part_row_$i" }) { i ->
                val pt = parts[i]
                val pos = when {
                    parts.size == 1 -> M3GroupPosition.SINGLE
                    i == 0 -> M3GroupPosition.FIRST
                    i == parts.lastIndex -> M3GroupPosition.LAST
                    else -> M3GroupPosition.MIDDLE
                }
                val subtitle = buildString {
                    append(pt.blockDevice)
                    if (pt.byNamePath.isNotBlank()) append("\n${pt.byNamePath}")
                }
                M3AtomicSpecRow(
                    label = "${pt.name} · ${pt.sizeReadable}",
                    value = subtitle,
                    position = pos,
                    mono = true,
                    forceStacked = true,
                    onCopied = onCopied
                )
            }
        }
    }

    if (selectedSub == 1 || q.isNotEmpty()) {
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
                        label = { Text(if (physicalOnly) "Partisi Fisik" else "Semua Mount", fontSize = 12.sp) }
                    )
                }
            }
        }
        val mounts = pm.mounts.filter { m ->
            (q.isNotEmpty() || !physicalOnly || m.isPhysical) &&
                (q.isEmpty() || m.mountPoint.lowercase().contains(q) || m.fsType.lowercase().contains(q) || m.flags.lowercase().contains(q))
        }
        items(mounts.size, key = { i -> "mount_row_$i" }) { i ->
            val m = mounts[i]
            val pos = when {
                mounts.size == 1 -> M3GroupPosition.SINGLE
                i == 0 -> M3GroupPosition.FIRST
                i == mounts.lastIndex -> M3GroupPosition.LAST
                else -> M3GroupPosition.MIDDLE
            }
            M3AtomicSpecRow(
                label = "${m.mountPoint} · ${m.fsType.uppercase()} (${m.accessMode})",
                value = "${m.source}\n${m.flags}",
                position = pos,
                mono = true,
                forceStacked = true,
                onCopied = onCopied
            )
        }
    }
}

// ── TAB 6: DRIVERS & CHIP (TAB TERPISAH PENUH & LENGKAP) ──

internal fun LazyListScope.driversTabItems(
    state: DeviceInfoUiState,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onCopied: (String) -> Unit
) {
    val dr = state.driversHardware
    renderSpecGroup(
        keyPrefix = "drv_chips",
        sectionTitle = "Chip & Sensor Utama",
        entries = listOf(
            SpecEntry("Touchscreen IC", dr.touchChip),
            SpecEntry("Node Driver Touch", dr.touchNode, mono = true),
            SpecEntry("Audio Sound Card", dr.audioSoundCard),
            SpecEntry("Audio PA / Smart Amp", dr.audioAmpChip),
            SpecEntry("Fingerprint Sensor IC", dr.fingerprintChip),
            SpecEntry("Haptic / Vibrator", dr.hapticChip),
            SpecEntry("WLAN / Bluetooth Chip", dr.wlanBtChip),
            SpecEntry("NFC Controller", dr.nfcChip),
            SpecEntry("Real-Time Clock (RTC)", dr.rtcChip, mono = true)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )

    renderSpecGroup(
        keyPrefix = "drv_sec_oem",
        sectionTitle = "Keamanan, Konektor & OEM",
        entries = listOf(
            SpecEntry("Hardware Security HAL", dr.securityHalSummary),
            SpecEntry("Biometrik Perangkat", dr.biometricDetail),
            SpecEntry("Port USB-C", dr.usbTypeCPortInfo, mono = true),
            SpecEntry("Perangkat Eksternal (HID)", dr.externalPeripherals),
            SpecEntry("Ultra-Wideband (UWB)", if (dr.hasUwb) "Didukung" else "Tidak"),
            SpecEntry("Infrared (IR Blaster)", if (dr.hasIrBlaster) "Didukung" else "Tidak"),
            SpecEntry("Info Proyek OEM", dr.oemProjectInfo)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )

    val pmicChips = dr.pmicChip.split(" · ").map { it.trim() }.filter { it.isNotBlank() && it != "—" }
    val chgChips = dr.chargerChip.split(" · ").map { it.trim() }.filter { it.isNotBlank() && it != "—" }
    val fgChips = dr.fuelGaugeChip.split(" · ").map { it.trim() }.filter { it.isNotBlank() && it != "—" }
    val usbChips = dr.usbSummary.split(" · ").map { it.trim() }.filter { it.isNotBlank() && it != "—" }
    if (state.searchQuery.isBlank() && (pmicChips.isNotEmpty() || chgChips.isNotEmpty() || fgChips.isNotEmpty() || usbChips.isNotEmpty())) {
        item(key = "drv_pwr_usb_hdr") { M3SectionHeader("Manajemen Daya, Charger & USB") }
        val chipSections = buildList {
            if (pmicChips.isNotEmpty()) add("PMIC & Sub-PMIC" to pmicChips)
            if (chgChips.isNotEmpty()) add("Charger, Charge Pump & Type-C PD" to chgChips)
            if (fgChips.isNotEmpty()) add("Fuel Gauge IC" to fgChips)
            if (usbChips.isNotEmpty()) add("USB Host & Gadget" to usbChips)
        }
        chipSections.forEachIndexed { idx, (label, list) ->
            val pos = when {
                chipSections.size == 1 -> M3GroupPosition.SINGLE
                idx == 0 -> M3GroupPosition.FIRST
                idx == chipSections.lastIndex -> M3GroupPosition.LAST
                else -> M3GroupPosition.MIDDLE
            }
            item(key = "drv_chip_grp_$idx") {
                M3ChipGroupRow(label = label, chips = list, position = pos)
            }
        }
    }

    fun busToItems(list: List<BusDeviceEntry>) = list.map {
        DetailSheetItem(label = it.name, value = it.detail, tag = it.busAddress, mono = true)
    }

    item(key = "drv_bus_hdr") { M3SectionHeader("Bus Driver Kernel & Perangkat Terhubung") }
    item(key = "drv_bus_i2c") {
        M3DrillDownRow(
            title = "I2C Bus Devices",
            subtitle = "Sensor, kamera, PMIC, charger, audio PA & touch di /sys/bus/i2c/devices",
            trailingText = "${dr.i2cDevices.size} dev",
            position = M3GroupPosition.FIRST,
            onClick = { onOpenSheet(DetailSheetPayload("I2C Bus Devices", "/sys/bus/i2c/devices/*", true, busToItems(dr.i2cDevices))) }
        )
    }
    item(key = "drv_bus_spi") {
        M3DrillDownRow(
            title = "SPI Bus Devices",
            subtitle = "Perangkat SPI di /sys/bus/spi/devices",
            trailingText = "${dr.spiDevices.size} dev",
            position = M3GroupPosition.MIDDLE,
            onClick = { onOpenSheet(DetailSheetPayload("SPI Bus Devices", "/sys/bus/spi/devices/*", true, busToItems(dr.spiDevices))) }
        )
    }
    item(key = "drv_bus_iio") {
        M3DrillDownRow(
            title = "IIO Sensor & ADC Devices",
            subtitle = "Industrial I/O ADC & sensor di /sys/bus/iio/devices",
            trailingText = "${dr.iioDevices.size} dev",
            position = M3GroupPosition.MIDDLE,
            onClick = { onOpenSheet(DetailSheetPayload("IIO Devices", "/sys/bus/iio/devices/*", true, busToItems(dr.iioDevices))) }
        )
    }
    item(key = "drv_bus_platform") {
        M3DrillDownRow(
            title = "Platform Drivers",
            subtitle = "Driver inti SoC di /sys/bus/platform/drivers",
            trailingText = "${dr.platformDrivers.size} drv",
            position = M3GroupPosition.MIDDLE,
            onClick = { onOpenSheet(DetailSheetPayload("Platform Drivers", "/sys/bus/platform/drivers", true, busToItems(dr.platformDrivers))) }
        )
    }
    item(key = "drv_bus_input") {
        M3DrillDownRow(
            title = "Input Devices (/proc/bus/input/devices)",
            subtitle = "Touchscreen, tombol fisik, headset jack & HID",
            trailingText = "${dr.inputDevices.size} dev",
            position = M3GroupPosition.MIDDLE,
            onClick = { onOpenSheet(DetailSheetPayload("Input Devices", "/proc/bus/input/devices", true, busToItems(dr.inputDevices))) }
        )
    }
    item(key = "drv_bus_usb") {
        M3DrillDownRow(
            title = "Perangkat USB Tersambung (OTG)",
            subtitle = if (dr.usbConnectedDevices.isEmpty()) "Belum ada perangkat USB eksternal tersambung" else "UsbManager device descriptors",
            trailingText = "${dr.usbConnectedDevices.size} usb",
            position = M3GroupPosition.MIDDLE,
            onClick = { onOpenSheet(DetailSheetPayload("USB Connected Devices", "UsbManager / /dev/bus/usb", true, busToItems(dr.usbConnectedDevices))) }
        )
    }
    item(key = "drv_bus_pcie_sdio") {
        M3DrillDownRow(
            title = "PCIe & SDIO Bus Devices",
            subtitle = "Modem 5G / Wi-Fi / peripheral di /sys/bus/pci & /sys/bus/sdio",
            trailingText = "${dr.pcieSdioDevices.size} dev",
            position = if (dr.kernelModules.isNotEmpty()) M3GroupPosition.MIDDLE else M3GroupPosition.LAST,
            onClick = { onOpenSheet(DetailSheetPayload("PCIe & SDIO Devices", "/sys/bus/pci & /sys/bus/sdio", true, busToItems(dr.pcieSdioDevices))) }
        )
    }
    if (dr.kernelModules.isNotEmpty()) {
        item(key = "drv_bus_modules") {
            M3DrillDownRow(
                title = "Loaded Kernel Modules (/proc/modules)",
                subtitle = "Daftar modul .ko yang aktif di kernel",
                trailingText = "${dr.kernelModules.size} mod",
                position = M3GroupPosition.LAST,
                onClick = { onOpenSheet(DetailSheetPayload("Kernel Modules", "/proc/modules", true, busToItems(dr.kernelModules))) }
            )
        }
    }
}

// ── TAB 7: LAYAR & MEDIA ──

internal fun LazyListScope.displayMediaTabItems(
    state: DeviceInfoUiState,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onLaunchTest: (HardwareTestType) -> Unit,
    onCopied: (String) -> Unit
) {
    val dm = state.displayMedia
    renderSpecGroup(
        keyPrefix = "disp_lcm",
        sectionTitle = "Layar & Panel LCM",
        entries = listOf(
            SpecEntry("Panel & Driver LCM", dm.panelName),
            SpecEntry("Node Sumber Panel", dm.panelNode, mono = true),
            SpecEntry("Resolusi Fisik", dm.resolutionPx),
            SpecEntry("Resolusi Logis", dm.resolutionDp),
            SpecEntry("Diagonal & Dimensi", dm.diagonalAndMm),
            SpecEntry("Density", dm.densityInfo),
            SpecEntry("Rasio Layar", dm.aspectRatio),
            SpecEntry("Refresh Rate Aktif", dm.currentRefreshHz),
            SpecEntry("Display Cutout", dm.cutoutInfo),
            SpecEntry("Luminance HDR", dm.luminanceRange),
            SpecEntry("Backlight Node", dm.backlightAndColorMode, mono = true),
            SpecEntry("Display Pipeline (HWC)", dm.displayPipelineHwc)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )
    if (dm.supportedRefreshChips.isNotEmpty()) {
        item(key = "disp_rr_chips") {
            Spacer(Modifier.height(4.dp))
            M3ChipGroupRow("Mode Refresh Rate Didukung", dm.supportedRefreshChips, M3GroupPosition.FIRST, accent = true)
        }
    }
    if (dm.hdrAndColorChips.isNotEmpty()) {
        item(key = "disp_hdr_chips") {
            M3ChipGroupRow("HDR & Wide Color Gamut", dm.hdrAndColorChips, M3GroupPosition.LAST)
        }
    }

    renderSpecGroup(
        keyPrefix = "disp_audio",
        sectionTitle = "Subsistem Audio & DRM",
        entries = listOf(
            SpecEntry("Sound Card ALSA", dm.soundCard),
            SpecEntry("Audio Hardware & Latency", dm.audioHardwareLatency),
            SpecEntry("Widevine Security Level", dm.widevineLevel),
            SpecEntry("Widevine Vendor & Versi", dm.widevineVendorVersion),
            SpecEntry("Widevine HDCP", dm.widevineHdcp),
            SpecEntry("Widevine System ID", dm.widevineSystemId, mono = true),
            SpecEntry("ClearKey DRM", dm.clearKeySupported),
            SpecEntry("DRM Lainnya (PlayReady / WisePlay)", dm.extraDrmSupport)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )
    if (dm.audioOutputRoutes.isNotEmpty()) {
        item(key = "disp_aud_routes") {
            Spacer(Modifier.height(4.dp))
            M3ChipGroupRow("Audio Output Routes", dm.audioOutputRoutes, M3GroupPosition.FIRST)
        }
    }
    if (dm.audioCapabilities.isNotEmpty()) {
        item(key = "disp_aud_caps") {
            M3ChipGroupRow("Kapabilitas Audio", dm.audioCapabilities, M3GroupPosition.LAST)
        }
    }

    item(key = "disp_codecs_hdr") { M3SectionHeader("Video Decode Matrix & Media Codecs") }
    if (dm.videoDecodeMatrix.isNotEmpty()) {
        item(key = "disp_vid_matrix") {
            M3ChipGroupRow("Hardware Decode Quick Matrix", dm.videoDecodeMatrix, M3GroupPosition.FIRST, accent = true)
        }
    }
    item(key = "disp_codecs_btn") {
        val hwCount = dm.codecs.count { it.isHardware }
        M3DrillDownRow(
            title = "Daftar Codec Hardware & Software",
            subtitle = "$hwCount Hardware Accelerated · ${dm.codecs.size - hwCount} Software",
            trailingText = "${dm.codecs.size} codec",
            position = if (dm.videoDecodeMatrix.isNotEmpty()) M3GroupPosition.LAST else M3GroupPosition.SINGLE,
            onClick = {
                onOpenSheet(
                    DetailSheetPayload(
                        title = "MediaCodecList (${dm.codecs.size})",
                        subtitle = "Cari AV1, HEVC, AVC, VP9, Opus, AAC",
                        searchable = true,
                        items = dm.codecs.map { c ->
                            val tag = (if (c.isHardware) "HW " else "SW ") + (if (c.isEncoder) "ENC" else "DEC")
                            DetailSheetItem(
                                label = c.name,
                                value = "${c.mimeTypes}${if (c.detail.isNotBlank()) " · ${c.detail}" else ""}",
                                tag = tag,
                                mono = true
                            )
                        }
                    )
                )
            }
        )
    }

    if (state.searchQuery.isBlank() || "tes test dead pixel multi touch haptic speaker mic earpiece tombol".contains(state.searchQuery.lowercase())) {
        item(key = "disp_hw_tests_hdr") { M3SectionHeader("Tes Layar, Sentuh & Audio", badge = "Interaktif") }
        item(key = "disp_test_pixel") {
            M3DrillDownRow(
                title = "Dead Pixel & Keseragaman Warna",
                subtitle = "Layar penuh RGB, Putih, Hitam OLED, Abu-abu 50% & Gradien",
                trailingText = "Mulai",
                position = M3GroupPosition.FIRST,
                onClick = { onLaunchTest(HardwareTestType.DEAD_PIXEL) }
            )
        }
        item(key = "disp_test_touch") {
            M3DrillDownRow(
                title = "Multi-Touch Tester",
                subtitle = "Uji jumlah jari simultan maksimal & koordinat sentuh real-time",
                trailingText = "Mulai",
                position = M3GroupPosition.MIDDLE,
                onClick = { onLaunchTest(HardwareTestType.MULTI_TOUCH) }
            )
        }
        item(key = "disp_test_touch_hz") {
            M3DrillDownRow(
                title = "Touch Sampling Rate Tester (Hz)",
                subtitle = "Ukur kecepatan polling sentuh layar nyata (termasuk sampel historis)",
                trailingText = "Mulai",
                position = M3GroupPosition.MIDDLE,
                onClick = { onLaunchTest(HardwareTestType.TOUCH_RATE_HZ) }
            )
        }
        item(key = "disp_test_haptic") {
            M3DrillDownRow(
                title = "Tes Haptic & Speaker Stereo",
                subtitle = "Uji pola motor getar & nada 440 Hz kanal Kiri / Stereo / Kanan",
                trailingText = "Mulai",
                position = M3GroupPosition.MIDDLE,
                onClick = { onLaunchTest(HardwareTestType.HAPTIC_SPEAKER) }
            )
        }
        item(key = "disp_test_mic_keys") {
            M3DrillDownRow(
                title = "Tes Mikrofon (dB), Earpiece & Tombol Volume",
                subtitle = "Uji VU meter mikrofon, speaker telinga 660 Hz, & tombol Vol+/Vol-",
                trailingText = "Mulai",
                position = M3GroupPosition.LAST,
                onClick = { onLaunchTest(HardwareTestType.MIC_EARPIECE_KEYS) }
            )
        }
    }
}

// ── TAB 8: BATERAI ──

internal fun LazyListScope.batteryTabItems(
    state: DeviceInfoUiState,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onCopied: (String) -> Unit
) {
    val b = state.battery
    renderSpecGroup(
        keyPrefix = "bat_live",
        sectionTitle = "Telemetri Daya Real-Time",
        sectionBadge = "Live · 2 dtk",
        entries = listOf(
            SpecEntry("Level & Status", "${b.levelPercent}% · ${b.status}"),
            SpecEntry("Suhu Baterai", b.tempC),
            SpecEntry("Tegangan Sel", b.voltageMv),
            SpecEntry("Arus Saat Ini", b.currentMa),
            SpecEntry("Daya Real-Time", b.livePowerWatts),
            SpecEntry("Sumber Daya", b.chargeSource),
            SpecEntry("Protokol Fast Charging", b.fastChargeProtocol),
            SpecEntry("Adaptor VBUS / IBUS", b.vbusIbusReading, mono = true)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )

    renderSpecGroup(
        keyPrefix = "bat_hw",
        sectionTitle = "Kapasitas & Kesehatan Sel",
        entries = listOf(
            SpecEntry("Kesehatan (API)", b.health),
            SpecEntry("Kapasitas Desain (Kernel)", b.designCapacityKernel),
            SpecEntry("Power Profile (Framework)", b.powerProfileCapacity),
            SpecEntry("Kapasitas Penuh Aktual", b.actualFullCapacity),
            SpecEntry("Estimasi Health", b.estimatedHealthPct),
            SpecEntry("Siklus Pengisian", b.cycleCount),
            SpecEntry("Teknologi Sel", b.technology)
        ),
        query = state.searchQuery,
        privacyShield = state.privacyShield,
        onCopied = onCopied
    )

    if (b.powerSupplyNodes.isNotEmpty()) {
        item(key = "bat_psu_hdr") { M3SectionHeader("Power Supply Nodes (/sys/class/power_supply)") }
        items(b.powerSupplyNodes.size, key = { i -> "bat_psu_$i" }) { i ->
            val node = b.powerSupplyNodes[i]
            val pos = when {
                b.powerSupplyNodes.size == 1 -> M3GroupPosition.SINGLE
                i == 0 -> M3GroupPosition.FIRST
                i == b.powerSupplyNodes.lastIndex -> M3GroupPosition.LAST
                else -> M3GroupPosition.MIDDLE
            }
            M3DrillDownRow(
                title = node.name,
                subtitle = "/sys/class/power_supply/${node.name}",
                trailingText = "${node.attributes.size} atribut",
                position = pos,
                onClick = {
                    onOpenSheet(DetailSheetPayload("power_supply/${node.name}", "Seluruh atribut sysfs terbaca", true, node.attributes))
                }
            )
        }
    }

    if (b.topWakelocks.isNotEmpty()) {
        item(key = "bat_wake_hdr") { M3SectionHeader("Standby & Kernel Wakelocks") }
        item(key = "bat_wake_btn") {
            M3DrillDownRow(
                title = "Top Kernel Wakelocks",
                subtitle = "Pelacak sumber pemicu baterai boros saat layar mati",
                trailingText = "${b.topWakelocks.size} top",
                position = M3GroupPosition.SINGLE,
                onClick = {
                    onOpenSheet(DetailSheetPayload("Top Kernel Wakelocks", "/sys/kernel/debug/wakeup_sources", true, b.topWakelocks))
                }
            )
        }
    }
}

// ── TAB 9: KAMERA & KONEKSI ──

internal fun LazyListScope.cameraNetTabItems(
    state: DeviceInfoUiState,
    selectedSub: Int,
    onSelectSub: (Int) -> Unit,
    onToggleLiveSensor: (String) -> Unit,
    onOpenSheet: (DetailSheetPayload) -> Unit,
    onLaunchTest: (HardwareTestType) -> Unit,
    onCopied: (String) -> Unit
) {
    val csc = state.cameraSensorsConn
    val q = state.searchQuery.trim().lowercase()

    if (q.isEmpty()) {
        item(key = "camnet_sub") {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Kamera", "Sensor & Termal", "Jaringan & BT").forEachIndexed { idx, lbl ->
                        val sel = selectedSub == idx
                        Surface(
                            modifier = Modifier.weight(1f).height(38.dp).clip(CircleShape).clickable { onSelectSub(idx) },
                            shape = CircleShape,
                            color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = lbl,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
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
        val cams = csc.cameras.filter { c -> q.isEmpty() || c.title.lowercase().contains(q) || c.kernelSensorIc.lowercase().contains(q) }
        if (cams.isNotEmpty()) {
            item(key = "cam_hdr") { M3SectionHeader("Kamera & Sensor Optik (Camera2 API)") }
            items(cams.size, key = { i -> "cam_$i" }) { i ->
                val cam = cams[i]
                val pos = when {
                    cams.size == 1 -> M3GroupPosition.SINGLE
                    i == 0 -> M3GroupPosition.FIRST
                    i == cams.lastIndex -> M3GroupPosition.LAST
                    else -> M3GroupPosition.MIDDLE
                }
                M3DrillDownRow(
                    title = cam.title,
                    subtitle = "${cam.kernelSensorIc} · ${cam.aperture} · ${cam.opticalFormat} · ${cam.hardwareLevel}",
                    trailingText = "Detail",
                    position = pos,
                    onClick = {
                        val items = buildList {
                            add(DetailSheetItem("Sensor Hardware IC", cam.kernelSensorIc, "Kernel", mono = true))
                            add(DetailSheetItem("Aperture", cam.aperture))
                            add(DetailSheetItem("Focal Length", cam.focalLength))
                            add(DetailSheetItem("Ekuivalen 35mm", cam.focal35mm))
                            add(DetailSheetItem("Field of View (View Angle)", cam.fovDegrees))
                            add(DetailSheetItem("Optical Format", cam.opticalFormat))
                            add(DetailSheetItem("Sensor Physical Size", cam.sensorSizeMm))
                            add(DetailSheetItem("Pixel Array", cam.pixelArray, mono = true))
                            add(DetailSheetItem("Pixel Pitch", cam.pixelPitchUm))
                            add(DetailSheetItem("Crop Factor", cam.cropFactor))
                            add(DetailSheetItem("Max Digital Zoom", cam.maxDigitalZoom))
                            add(DetailSheetItem("Color Filter Arrangement", cam.colorFilter))
                            add(DetailSheetItem("Camera2 Hardware Level", cam.hardwareLevel))
                            add(DetailSheetItem("Rentang ISO", cam.isoRange, mono = true))
                            add(DetailSheetItem("Rentang Shutter (Exposure)", cam.exposureRange, mono = true))
                            add(DetailSheetItem("Stabilisasi Video", cam.videoStabilization))
                            add(DetailSheetItem("Resolusi Video Maks", cam.maxVideoResolution, mono = true))
                            if (cam.photoResolutions.isNotEmpty()) {
                                add(DetailSheetItem("Resolusi Foto (JPEG)", cam.photoResolutions.joinToString("\n"), "${cam.photoResolutions.size} mode", mono = true))
                            }
                            if (cam.rawResolutions.isNotEmpty()) {
                                add(DetailSheetItem("Resolusi RAW / DNG", cam.rawResolutions.joinToString("\n"), "RAW", mono = true))
                            }
                            if (cam.highSpeedVideo.isNotEmpty()) {
                                add(DetailSheetItem("High-Speed Slow-Mo Video", cam.highSpeedVideo.joinToString("\n"), "Slow-Mo", mono = true))
                            }
                            add(DetailSheetItem("Target FPS Ranges", cam.fpsRanges, mono = true))
                            if (cam.afModes.isNotEmpty()) {
                                add(DetailSheetItem("Focus Modes (AF)", cam.afModes.joinToString(", ")))
                            }
                            if (cam.capabilities.isNotEmpty()) {
                                add(DetailSheetItem("Kapabilitas", cam.capabilities.joinToString(", ")))
                            }
                        }
                        onOpenSheet(DetailSheetPayload(cam.title, "Dump CameraCharacteristics & StreamConfigurationMap", false, items))
                    }
                )
            }
        }
    }

    if (selectedSub == 1 || q.isNotEmpty()) {
        if (q.isEmpty() || "kompas compass waterpass inclinometer".contains(q)) {
            item(key = "sens_tools_hdr") { M3SectionHeader("Alat Uji Orientasi & Termal", badge = "Live") }
            item(key = "sens_compass_btn") {
                M3DrillDownRow(
                    title = "Kompas Digital & Waterpass",
                    subtitle = "Dial kompas visual (Azimuth °) & waterpass kemiringan real-time",
                    trailingText = "Uji",
                    position = if (csc.thermalZones.isNotEmpty()) M3GroupPosition.FIRST else M3GroupPosition.SINGLE,
                    onClick = { onLaunchTest(HardwareTestType.COMPASS_LEVEL) }
                )
            }
            if (csc.thermalZones.isNotEmpty()) {
                item(key = "tz_btn") {
                    M3DrillDownRow(
                        title = "Thermal Zones Kernel",
                        subtitle = "Inspeksi suhu seluruh sensor /sys/class/thermal/thermal_zone*",
                        trailingText = "${csc.thermalZones.size} zona",
                        position = M3GroupPosition.LAST,
                        onClick = { onOpenSheet(DetailSheetPayload("Thermal Zones", "/sys/class/thermal/thermal_zone*", true, csc.thermalZones)) }
                    )
                }
            }
        }
        val sensors = csc.sensors.filter { s -> q.isEmpty() || s.name.lowercase().contains(q) || s.vendor.lowercase().contains(q) }
        if (sensors.isNotEmpty()) {
            item(key = "sens_hdr") { M3SectionHeader("Sensor MEMS", badge = "Ketuk uji live") }
            items(sensors.size, key = { i -> "sens_$i" }) { i ->
                val s = sensors[i]
                val pos = when {
                    sensors.size == 1 -> M3GroupPosition.SINGLE
                    i == 0 -> M3GroupPosition.FIRST
                    i == sensors.lastIndex -> M3GroupPosition.LAST
                    else -> M3GroupPosition.MIDDLE
                }
                val isLive = state.activeLiveSensorKey == s.key
                val semantic = LocalLynxSemanticColors.current
                val shape = m3RowShape(pos)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 1.dp)
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.surfaceContainer, shape)
                        .clickable { onToggleLiveSensor(s.key) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(s.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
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
                                color = if (isLive) semantic.safe else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = if (isLive) "Hentikan" else "Uji Live",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isLive) semantic.safe else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }

    if (selectedSub == 2 || q.isNotEmpty()) {
        val cn = csc.connectivity
        renderSpecGroup(
            keyPrefix = "net_wifi",
            sectionTitle = "Wi-Fi & Jaringan Lokal",
            entries = listOf(
                SpecEntry("Status Wi-Fi", cn.wifiStatus),
                SpecEntry("SSID", cn.wifiSsid, sensitive = true),
                SpecEntry("BSSID", cn.wifiBssid, mono = true, sensitive = true),
                SpecEntry("Standar Wi-Fi", cn.wifiStandard),
                SpecEntry("Link Speed", cn.wifiLinkSpeed),
                SpecEntry("Channel & Frekuensi", cn.wifiChannelDetail),
                SpecEntry("Kekuatan Sinyal", cn.wifiRssi),
                SpecEntry("IPv4 Lokal", cn.wifiIpV4, mono = true, sensitive = true),
                SpecEntry("IPv6", cn.wifiIpV6, mono = true, sensitive = true),
                SpecEntry("Gateway", cn.wifiGateway, mono = true, sensitive = true),
                SpecEntry("DNS Server", cn.wifiDns, mono = true, sensitive = true),
                SpecEntry("MAC Address", cn.wifiMac, mono = true, sensitive = true),
                SpecEntry("Status VPN", cn.wifiVpnStatus)
            ),
            query = state.searchQuery,
            privacyShield = state.privacyShield,
            onCopied = onCopied
        )
        if (cn.wifiFeatures.isNotEmpty()) {
            item(key = "net_wifi_feats") {
                Spacer(Modifier.height(4.dp))
                M3ChipGroupRow("Fitur Wi-Fi Didukung", cn.wifiFeatures, M3GroupPosition.SINGLE)
            }
        }
        renderSpecGroup(
            keyPrefix = "net_cell",
            sectionTitle = "Seluler, Bluetooth & GNSS",
            entries = listOf(
                SpecEntry("SIM & eSIM", cn.simSummary),
                SpecEntry("Operator", cn.cellOperator, sensitive = true),
                SpecEntry("Negara ISO", cn.cellCountryIso),
                SpecEntry("Status Data Seluler", cn.cellNetworkType),
                SpecEntry("Teknologi Radio Seluler", cn.cellRadioDetail),
                SpecEntry("VoLTE / VoWiFi (IMS)", cn.volteVowifiStatus),
                SpecEntry("Kekuatan Sinyal Seluler", cn.cellSignalStrength),
                SpecEntry("Bluetooth", cn.bluetoothState)
            ),
            query = state.searchQuery,
            privacyShield = state.privacyShield,
            onCopied = onCopied
        )
        if (cn.simSlotsDetail.isNotEmpty()) {
            item(key = "net_sim_slots") {
                Spacer(Modifier.height(4.dp))
                val slotsDisplay = if (state.privacyShield) {
                    cn.simSlotsDetail.mapIndexed { idx, _ -> "SIM ${idx + 1}: [Disensor]" }
                } else cn.simSlotsDetail
                M3ChipGroupRow("Status Slot Dual-SIM", slotsDisplay, M3GroupPosition.SINGLE)
            }
        }
        if (cn.bluetoothFeatures.isNotEmpty()) {
            item(key = "net_bt_feats") {
                Spacer(Modifier.height(4.dp))
                M3ChipGroupRow("Fitur Bluetooth LE / 5", cn.bluetoothFeatures, M3GroupPosition.FIRST)
            }
        }
        if (cn.bluetoothAudioCodecs.isNotEmpty()) {
            item(key = "net_bt_codecs") {
                M3ChipGroupRow("Bluetooth Audio Codecs", cn.bluetoothAudioCodecs, M3GroupPosition.MIDDLE)
            }
        }
        if (cn.gnssFeatures.isNotEmpty()) {
            item(key = "net_gnss_feats") {
                M3ChipGroupRow("Kapabilitas GNSS / Lokasi", cn.gnssFeatures, M3GroupPosition.MIDDLE)
            }
        }
        if (cn.nfcCapabilities.isNotEmpty()) {
            item(key = "net_nfc_caps") {
                M3ChipGroupRow("Kapabilitas NFC & Secure Element", cn.nfcCapabilities, M3GroupPosition.MIDDLE)
            }
        }
        if (cn.networkInterfaces.isNotEmpty()) {
            item(key = "net_ifaces_btn") {
                M3DrillDownRow(
                    title = "Network Interfaces (/sys/class/net)",
                    subtitle = "Status interface & total data RX / TX sejak boot",
                    trailingText = "${cn.networkInterfaces.size} iface",
                    position = M3GroupPosition.MIDDLE,
                    onClick = {
                        onOpenSheet(DetailSheetPayload("Network Interfaces", "/sys/class/net/*", true, cn.networkInterfaces))
                    }
                )
            }
        }
        item(key = "net_gnss_live_btn") {
            M3DrillDownRow(
                title = "Uji Satelit GNSS / GPS Live",
                subtitle = "Pantau jumlah satelit in-view & fix per konstelasi",
                trailingText = "Live",
                position = M3GroupPosition.LAST,
                onClick = { onLaunchTest(HardwareTestType.GNSS_SATELLITES) }
            )
        }
    }
}
