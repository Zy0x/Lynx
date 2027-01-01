package com.noir.lynx.feature.rootmodules.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.rootmodules.model.EcosystemCategory
import com.noir.lynx.feature.rootmodules.model.EcosystemTone
import com.noir.lynx.feature.rootmodules.model.MetaModuleInfo
import com.noir.lynx.feature.rootmodules.model.MetaModuleStatus
import com.noir.lynx.feature.rootmodules.model.RootEnvironmentReport
import com.noir.lynx.feature.rootmodules.model.SusfsInfo
import com.noir.lynx.feature.rootmodules.model.SusfsStatus
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RootEcosystemCard(
    report: RootEnvironmentReport,
    en: Boolean,
    onOpenDetail: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    fun t(id: String, english: String) = if (en) english else id

    val (metaBadge, metaColor) = metaStatusVisual(report.metaModule.status, en, sem.safe, sem.warn, sem.danger, cs.tertiary, cs.onSurfaceVariant)
    val metaSub = metaSummaryLine(report.metaModule, en)

    val (susfsBadge, susfsColor) = susfsStatusVisual(report.susfs.status, en, sem.safe, sem.warn, cs.primary, cs.tertiary, cs.onSurfaceVariant)
    val susfsSub = susfsSummaryLine(report.susfs, en)

    val summaryChips = report.items.filter { it.key != "kernel_fs" }
    val visibleChips = summaryChips.take(6)
    val extraCount = (summaryChips.size - visibleChips.size).coerceAtLeast(0)

    Surface(
        onClick = onOpenDetail,
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(0.6.dp, cs.outlineVariant.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = t("Ekosistem & deteksi root", "Root stack & detection"),
                    color = cs.onSurface,
                    fontSize = 12.6.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = t("Detail", "Details"),
                    color = cs.primary,
                    fontSize = 11.2.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(18.dp)
                )
            }

            SettingsInsetDivider(startPadding = 14.dp)

            // Meta-Module row
            EcoSummaryRow(
                title = "Meta-Module",
                subtitle = metaSub,
                badge = metaBadge,
                badgeColor = metaColor
            )

            SettingsInsetDivider(startPadding = 14.dp)

            // SUSFS row
            EcoSummaryRow(
                title = "SUSFS",
                subtitle = susfsSub,
                badge = susfsBadge,
                badgeColor = susfsColor
            )

            if (visibleChips.isNotEmpty()) {
                SettingsInsetDivider(startPadding = 14.dp)
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    visibleChips.forEach { item ->
                        val chipColor = when (item.tone) {
                            EcosystemTone.ACTIVE -> sem.safe
                            EcosystemTone.INFO -> cs.primary
                            EcosystemTone.WARN -> sem.warn
                            EcosystemTone.NEUTRAL -> cs.onSurfaceVariant
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = chipColor.copy(alpha = 0.11f),
                            border = BorderStroke(0.6.dp, chipColor.copy(alpha = 0.28f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(5.dp)
                                        .clip(CircleShape)
                                        .background(chipColor)
                                )
                                Text(
                                    text = item.label,
                                    color = cs.onSurface,
                                    fontSize = 10.2.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                if (item.value.isNotBlank()) {
                                    val chipVal = if (item.key == "zygisk") {
                                        item.value.removePrefix("Zygisk ").trim()
                                    } else item.value
                                    Text(
                                        text = chipVal,
                                        color = cs.onSurfaceVariant,
                                        fontSize = 9.8.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    if (extraCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = settingsControlTrackColor()
                        ) {
                            Text(
                                text = "+$extraCount ${t("lainnya", "more")}",
                                color = cs.onSurfaceVariant,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RootEnvironmentOverlay(
    report: RootEnvironmentReport,
    en: Boolean,
    onDismiss: () -> Unit,
    onCopyReport: (String) -> Unit,
    onOpenModule: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    fun t(id: String, english: String) = if (en) english else id

    val (metaBadge, metaColor) = metaStatusVisual(report.metaModule.status, en, sem.safe, sem.warn, sem.danger, cs.tertiary, cs.onSurfaceVariant)
    val (susfsBadge, susfsColor) = susfsStatusVisual(report.susfs.status, en, sem.safe, sem.warn, cs.primary, cs.tertiary, cs.onSurfaceVariant)

    LynxFullScreenOverlay(
        title = t("Ekosistem & kernel root", "Root stack & kernel"),
        subtitle = "${report.host.variantName} ${report.host.version} · ${report.host.selinuxMode}",
        showBackArrow = true,
        onDismiss = onDismiss,
        actions = {
            IconButton(
                onClick = { onCopyReport(formatEnvironmentReport(report, en)) },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Rounded.ContentCopy, t("Salin laporan", "Copy report"))
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Root Manager section
            EcoSectionHeader(t("Manajer root", "Root manager"), Icons.Rounded.Security)
            Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                Column {
                    EcoKvRow(t("Varian", "Variant"), report.host.variantName)
                    SettingsInsetDivider(startPadding = 14.dp)
                    EcoKvRow(t("Versi", "Version"), report.host.version, mono = true)
                    if (report.host.runtimeMode.isNotBlank()) {
                        SettingsInsetDivider(startPadding = 14.dp)
                        EcoKvRow(t("Mode runtime", "Runtime mode"), report.host.runtimeMode)
                    }
                    if (report.host.uapiVersion.isNotBlank() || report.host.kernelVersionCode.isNotBlank()) {
                        SettingsInsetDivider(startPadding = 14.dp)
                        val kMeta = buildList {
                            if (report.host.kernelVersionCode.isNotBlank()) add("code ${report.host.kernelVersionCode}")
                            if (report.host.uapiVersion.isNotBlank()) add("UAPI ${report.host.uapiVersion}")
                        }.joinToString(" · ")
                        EcoKvRow(t("Info kernel root", "Root kernel info"), kMeta, mono = true)
                    }
                    SettingsInsetDivider(startPadding = 14.dp)
                    EcoKvRow(t("Metode mount", "Mount method"), report.host.mountMethodLabel)
                    SettingsInsetDivider(startPadding = 14.dp)
                    EcoKvRow("SELinux", report.host.selinuxMode, mono = true)
                    SettingsInsetDivider(startPadding = 14.dp)
                    EcoKvRow(t("Direktori modul", "Modules dir"), report.host.modulesDir, mono = true)
                }
            }

            // 2. Meta-Module section
            EcoSectionHeader("Meta-Module", Icons.Rounded.Extension)
            Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = report.metaModule.activeModuleName.ifBlank {
                                    when (report.metaModule.status) {
                                        MetaModuleStatus.NOT_NEEDED -> t("Tidak diperlukan", "Not required")
                                        else -> t("Belum terpasang", "Not installed")
                                    }
                                },
                                fontSize = 13.4.sp,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface
                            )
                            Text(
                                text = metaDescriptionLine(report.metaModule, en),
                                fontSize = 11.2.sp,
                                color = cs.onSurfaceVariant,
                                lineHeight = 16.sp
                            )
                        }
                        EcoStatusPill(metaBadge, metaColor)
                    }
                    if (report.metaModule.activeModuleId.isNotBlank()) {
                        SettingsInsetDivider(startPadding = 14.dp)
                        EcoKvRow(t("ID & versi", "ID & version"), "${report.metaModule.activeModuleId} · ${report.metaModule.activeVersion}", mono = true)
                        SettingsInsetDivider(startPadding = 14.dp)
                        EcoKvRow(t("Backend mount", "Mount backend"), report.metaModule.mountBackend.ifBlank { "—" })
                    }
                    if (report.metaModule.symlinkExists) {
                        SettingsInsetDivider(startPadding = 14.dp)
                        EcoKvRow("/data/adb/metamodule", report.metaModule.symlinkTarget, mono = true)
                    }
                    report.metaModule.activeRulesCount?.let { count ->
                        SettingsInsetDivider(startPadding = 14.dp)
                        EcoKvRow(t("Aturan VFS aktif", "Active VFS rules"), "$count ${t("aturan", if (count == 1) "rule" else "rules")}", mono = true)
                    }
                    if (report.metaModule.activeModuleId.isNotBlank() && report.metaModule.kernelSupportLabel.isNotBlank()) {
                        SettingsInsetDivider(startPadding = 14.dp)
                        EcoKvRow(
                            t("Dukungan kernel", "Kernel support"),
                            "${report.metaModule.kernelSupportLabel} (${if (report.metaModule.hasKernelConfigSupport) t("Ya", "Yes") else t("Tidak terdeteksi", "Not detected")})",
                            valueColor = if (report.metaModule.hasKernelConfigSupport) sem.safe else sem.warn
                        )
                    }
                    if (report.metaModule.allMetaModuleIds.size > 1) {
                        SettingsInsetDivider(startPadding = 14.dp)
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Rounded.WarningAmber, null, tint = sem.danger, modifier = Modifier.size(16.dp))
                            Text(
                                text = t(
                                    "Ditemukan lebih dari satu Meta-Module: ${report.metaModule.allMetaModuleIds.joinToString(", ")}. Hanya satu yang boleh aktif.",
                                    "Multiple Meta-Modules detected: ${report.metaModule.allMetaModuleIds.joinToString(", ")}. Only one should be active."
                                ),
                                color = sem.danger,
                                fontSize = 11.2.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                    if (report.metaModule.hooks.isNotEmpty()) {
                        SettingsInsetDivider(startPadding = 14.dp)
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(t("Hook terdeteksi", "Detected hooks"), color = cs.onSurfaceVariant, fontSize = 11.sp)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                report.metaModule.hooks.forEach { h ->
                                    Surface(shape = RoundedCornerShape(7.dp), color = settingsControlTrackColor()) {
                                        Text(
                                            h,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.2.sp,
                                            color = cs.onSurface,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (report.metaModule.activeModuleId.isNotBlank()) {
                        SettingsInsetDivider(startPadding = 14.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            FilledTonalButton(
                                onClick = { onOpenModule(report.metaModule.activeModuleId) },
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                modifier = Modifier.defaultMinSize(minHeight = 42.dp)
                            ) {
                                Text(t("Buka modul", "Open module"), fontSize = 11.6.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // 3. SUSFS section
            EcoSectionHeader("SUSFS", Icons.Rounded.Security)
            Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = when (report.susfs.status) {
                                    SusfsStatus.ACTIVE -> if (report.susfs.version.isNotBlank()) "SUSFS ${report.susfs.version}" else t("SUSFS aktif", "SUSFS active")
                                    SusfsStatus.KERNEL_ONLY -> t("Kernel siap · tanpa modul", "Kernel ready · no module")
                                    SusfsStatus.MODULE_ONLY -> t("Modul ada · kernel tidak cocok", "Module only · no kernel patch")
                                    SusfsStatus.PENDING_REBOOT -> t("Menunggu mulai ulang", "Pending reboot")
                                    SusfsStatus.DISABLED -> t("Modul SUSFS nonaktif", "SUSFS module disabled")
                                    SusfsStatus.NOT_DETECTED -> t("Tidak terdeteksi", "Not detected")
                                },
                                fontSize = 13.4.sp,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSurface
                            )
                            Text(
                                text = susfsDescriptionLine(report.susfs, en),
                                fontSize = 11.2.sp,
                                color = cs.onSurfaceVariant,
                                lineHeight = 16.sp
                            )
                        }
                        EcoStatusPill(susfsBadge, susfsColor)
                    }
                    if (report.susfs.variant.isNotBlank()) {
                        SettingsInsetDivider(startPadding = 14.dp)
                        EcoKvRow(t("Varian kernel", "Kernel variant"), report.susfs.variant, mono = true)
                    }
                    if (report.susfs.source.isNotBlank()) {
                        SettingsInsetDivider(startPadding = 14.dp)
                        EcoKvRow(t("Sumber deteksi", "Detection source"), report.susfs.source, mono = true)
                    }
                    if (report.susfs.moduleId.isNotBlank()) {
                        SettingsInsetDivider(startPadding = 14.dp)
                        EcoKvRow(t("Modul pendamping", "Companion module"), "${report.susfs.moduleName} (${report.susfs.moduleVersion})")
                    }
                    if (report.susfs.symbolsHidden) {
                        SettingsInsetDivider(startPadding = 14.dp)
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Rounded.Info, null, tint = cs.primary, modifier = Modifier.size(16.dp))
                            Text(
                                text = t(
                                    "HIDE_KSU_SUSFS_SYMBOLS aktif: simbol kernel SUSFS sengaja disembunyikan dari /proc/kallsyms.",
                                    "HIDE_KSU_SUSFS_SYMBOLS enabled: SUSFS kernel symbols are intentionally hidden from /proc/kallsyms."
                                ),
                                color = cs.onSurfaceVariant,
                                fontSize = 11.sp,
                                lineHeight = 15.5.sp
                            )
                        }
                    }
                    if (report.susfs.enabledFeatures.isNotEmpty()) {
                        SettingsInsetDivider(startPadding = 14.dp)
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = t(
                                    "Fitur aktif (${report.susfs.enabledFeatures.size})",
                                    "Enabled features (${report.susfs.enabledFeatures.size})"
                                ),
                                color = cs.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                report.susfs.enabledFeatures.forEach { feat ->
                                    Surface(shape = RoundedCornerShape(7.dp), color = cs.primary.copy(alpha = 0.11f)) {
                                        Text(
                                            feat,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 9.8.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = cs.primary,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (report.susfs.moduleId.isNotBlank()) {
                        SettingsInsetDivider(startPadding = 14.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            FilledTonalButton(
                                onClick = { onOpenModule(report.susfs.moduleId) },
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                modifier = Modifier.defaultMinSize(minHeight = 42.dp)
                            ) {
                                Text(t("Buka modul", "Open module"), fontSize = 11.6.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // 4. Companion Ecosystem & Kernel FS
            if (report.items.isNotEmpty()) {
                val grouped = report.items.groupBy { it.category }
                val order = listOf(
                    EcosystemCategory.FRAMEWORK to t("Framework hook", "Hook frameworks"),
                    EcosystemCategory.INTEGRITY to t("Integritas & attestasi", "Integrity & attestation"),
                    EcosystemCategory.HIDE to t("Anti-deteksi & privasi", "Hiding & privacy"),
                    EcosystemCategory.NETWORK to t("Jaringan & hosts", "Network & hosts"),
                    EcosystemCategory.UTILITY to t("Utilitas CLI", "CLI utilities"),
                    EcosystemCategory.KERNEL to t("Driver filesystem kernel", "Kernel filesystem drivers")
                )
                order.forEach { (cat, title) ->
                    val list = grouped[cat].orEmpty()
                    if (list.isEmpty()) return@forEach
                    EcoSectionHeader(title, Icons.Rounded.Extension)
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                        Column {
                            list.forEachIndexed { idx, item ->
                                if (idx > 0) SettingsInsetDivider(startPadding = 14.dp)
                                val toneColor = when (item.tone) {
                                    EcosystemTone.ACTIVE -> sem.safe
                                    EcosystemTone.INFO -> cs.primary
                                    EcosystemTone.WARN -> sem.warn
                                    EcosystemTone.NEUTRAL -> cs.onSurfaceVariant
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = item.moduleId.isNotBlank()) { onOpenModule(item.moduleId) }
                                        .defaultMinSize(minHeight = 48.dp)
                                        .padding(horizontal = 14.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(toneColor)
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(item.label, fontSize = 12.8.sp, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                                        if (item.detail.isNotBlank()) {
                                            Text(item.detail, fontSize = 10.8.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    Text(
                                        text = item.value,
                                        color = if (item.tone == EcosystemTone.NEUTRAL) cs.onSurfaceVariant else toneColor,
                                        fontSize = 11.2.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (item.moduleId.isNotBlank()) {
                                        Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EcoSummaryRow(title: String, subtitle: String, badge: String, badgeColor: Color) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, color = cs.onSurface, fontSize = 12.2.sp, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle,
                color = cs.onSurfaceVariant,
                fontSize = 10.8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        EcoStatusPill(badge, badgeColor)
    }
}

@Composable
private fun EcoStatusPill(text: String, color: Color) {
    Surface(shape = CircleShape, color = color.copy(alpha = 0.14f)) {
        Text(
            text = text,
            color = color,
            fontSize = 9.8.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun EcoSectionHeader(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val cs = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(start = 2.dp, top = 2.dp)
    ) {
        Icon(icon, null, tint = cs.primary, modifier = Modifier.size(15.dp))
        Text(title, color = cs.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun EcoKvRow(
    label: String,
    value: String,
    mono: Boolean = false,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = cs.onSurfaceVariant, fontSize = 11.4.sp)
        Text(
            text = value,
            color = valueColor,
            fontSize = if (mono) 10.6.sp else 11.2.sp,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun metaStatusVisual(
    status: MetaModuleStatus,
    en: Boolean,
    safe: Color,
    warn: Color,
    danger: Color,
    tertiary: Color,
    neutral: Color
): Pair<String, Color> = when (status) {
    MetaModuleStatus.ACTIVE -> (if (en) "Active" else "Aktif") to safe
    MetaModuleStatus.MISSING_REQUIRED -> (if (en) "Missing" else "Belum ada") to warn
    MetaModuleStatus.NOT_NEEDED -> (if (en) "Built-in" else "Bawaan") to neutral
    MetaModuleStatus.PENDING_REBOOT -> (if (en) "Reboot" else "Restart") to tertiary
    MetaModuleStatus.DISABLED -> (if (en) "Disabled" else "Nonaktif") to warn
    MetaModuleStatus.CONFLICT -> (if (en) "Conflict" else "Konflik") to danger
}

private fun susfsStatusVisual(
    status: SusfsStatus,
    en: Boolean,
    safe: Color,
    warn: Color,
    info: Color,
    tertiary: Color,
    neutral: Color
): Pair<String, Color> = when (status) {
    SusfsStatus.ACTIVE -> (if (en) "Active" else "Aktif") to safe
    SusfsStatus.KERNEL_ONLY -> (if (en) "Kernel ready" else "Kernel siap") to info
    SusfsStatus.MODULE_ONLY -> (if (en) "No kernel" else "Tanpa patch") to warn
    SusfsStatus.PENDING_REBOOT -> (if (en) "Reboot" else "Restart") to tertiary
    SusfsStatus.DISABLED -> (if (en) "Disabled" else "Nonaktif") to warn
    SusfsStatus.NOT_DETECTED -> (if (en) "Not found" else "Tidak ada") to neutral
}

private fun metaSummaryLine(meta: MetaModuleInfo, en: Boolean): String = when (meta.status) {
    MetaModuleStatus.ACTIVE -> buildString {
        append(meta.activeModuleName.ifBlank { meta.activeModuleId })
        if (meta.activeVersion.isNotBlank() && meta.activeVersion != "—") append(" ").append(meta.activeVersion)
        if (meta.mountBackend.isNotBlank()) append(" · ").append(meta.mountBackend)
        meta.activeRulesCount?.let { c ->
            append(" · ").append(if (en) "$c rules" else "$c aturan")
        }
    }
    MetaModuleStatus.MISSING_REQUIRED -> if (en) "Install a metamodule to mount /system overlays" else "Pasang meta-module agar mount /system aktif"
    MetaModuleStatus.NOT_NEEDED -> if (en) "Native Magic Mount active" else "Magic Mount bawaan aktif"
    MetaModuleStatus.PENDING_REBOOT -> if (en) "${meta.activeModuleName} · reboot to activate" else "${meta.activeModuleName} · restart untuk aktif"
    MetaModuleStatus.DISABLED -> if (en) "${meta.activeModuleName} · disabled or marked remove" else "${meta.activeModuleName} · nonaktif atau ditandai hapus"
    MetaModuleStatus.CONFLICT -> if (en) "${meta.allMetaModuleIds.size} metamodules detected" else "${meta.allMetaModuleIds.size} meta-module terdeteksi"
}

private fun metaDescriptionLine(meta: MetaModuleInfo, en: Boolean): String = when (meta.status) {
    MetaModuleStatus.ACTIVE -> if (en) "Active mount handler linked at /data/adb/metamodule." else "Pengelola mount aktif terhubung di /data/adb/metamodule."
    MetaModuleStatus.MISSING_REQUIRED -> if (en) "Your root host uses metamodules for systemless mounts. Install one such as NoMount, meta-overlayfs, or Hybrid Mount." else "Manajer root ini memakai meta-module untuk mount systemless. Pasang salah satu seperti NoMount, meta-overlayfs, atau Hybrid Mount."
    MetaModuleStatus.NOT_NEEDED -> if (en) "This root host handles module mounting directly without a separate metamodule." else "Manajer root ini mengelola mount modul secara bawaan tanpa meta-module terpisah."
    MetaModuleStatus.PENDING_REBOOT -> if (en) "A metamodule was found but needs a reboot to finish linking." else "Meta-module terdeteksi, namun perlu mulai ulang agar aktif sepenuhnya."
    MetaModuleStatus.DISABLED -> if (en) "The active metamodule is disabled or pending removal." else "Meta-module aktif sedang dinonaktifkan atau ditandai hapus."
    MetaModuleStatus.CONFLICT -> if (en) "Only one metamodule may be installed at a time to avoid mount collisions." else "Hanya satu meta-module yang boleh aktif agar tidak terjadi bentrok mount."
}

private fun susfsSummaryLine(susfs: SusfsInfo, en: Boolean): String = when (susfs.status) {
    SusfsStatus.ACTIVE -> buildList {
        if (susfs.version.isNotBlank()) add(susfs.version)
        if (susfs.variant.isNotBlank()) add(susfs.variant)
        if (susfs.enabledFeatures.isNotEmpty()) {
            add(if (en) "${susfs.enabledFeatures.size} features" else "${susfs.enabledFeatures.size} fitur")
        }
    }.joinToString(" · ").ifBlank { if (en) "Binary responding" else "Biner aktif" }
    SusfsStatus.KERNEL_ONLY -> if (en) {
        "Kernel patched · ${susfs.enabledFeatures.size} features · no module"
    } else {
        "Kernel ter-patch · ${susfs.enabledFeatures.size} fitur · tanpa modul"
    }
    SusfsStatus.MODULE_ONLY -> if (en) {
        "${susfs.moduleName.ifBlank { "susfs4ksu" }} installed · kernel patch not detected"
    } else {
        "${susfs.moduleName.ifBlank { "susfs4ksu" }} terpasang · patch kernel tidak terdeteksi"
    }
    SusfsStatus.PENDING_REBOOT -> if (en) "${susfs.moduleName} · reboot to apply" else "${susfs.moduleName} · restart untuk menerapkan"
    SusfsStatus.DISABLED -> if (en) "${susfs.moduleName} · disabled" else "${susfs.moduleName} · nonaktif"
    SusfsStatus.NOT_DETECTED -> if (en) "No kernel patch or userspace module detected" else "Belum ada patch kernel maupun modul userspace"
}

private fun susfsDescriptionLine(susfs: SusfsInfo, en: Boolean): String = when (susfs.status) {
    SusfsStatus.ACTIVE -> if (en) "Kernel patch and ksu_susfs userspace helper are both active." else "Patch kernel dan utilitas userspace ksu_susfs aktif bersamaan."
    SusfsStatus.KERNEL_ONLY -> if (en) "SUSFS is compiled into the running kernel, but the userspace module (susfs4ksu / ksu_susfs) is not installed." else "SUSFS sudah terkompilasi di kernel aktif, tetapi modul userspace (susfs4ksu / ksu_susfs) belum terpasang."
    SusfsStatus.MODULE_ONLY -> if (en) "The SUSFS userspace module exists, but the kernel does not report CONFIG_KSU_SUSFS=y or a live SUSFS interface." else "Modul userspace SUSFS ada, tetapi kernel tidak melaporkan CONFIG_KSU_SUSFS=y atau antarmuka SUSFS aktif."
    SusfsStatus.PENDING_REBOOT -> if (en) "SUSFS module update is staged for the next reboot." else "Pembaruan modul SUSFS menunggu mulai ulang berikutnya."
    SusfsStatus.DISABLED -> if (en) "SUSFS module is disabled or marked for removal." else "Modul SUSFS sedang dinonaktifkan atau ditandai hapus."
    SusfsStatus.NOT_DETECTED -> if (en) "No SUSFS kernel flags, sysfs interface, binary, or module found on this device." else "Tidak ditemukan flag kernel, sysfs, biner, maupun modul SUSFS di perangkat ini."
}

private fun formatEnvironmentReport(report: RootEnvironmentReport, en: Boolean): String = buildString {
    appendLine("Lynx Root Stack & Kernel Report")
    appendLine("Host: ${report.host.variantName} ${report.host.version}" +
        (if (report.host.runtimeMode.isNotBlank()) " [${report.host.runtimeMode}]" else "") +
        (if (report.host.uapiVersion.isNotBlank()) " (UAPI ${report.host.uapiVersion})" else ""))
    appendLine("Mount: ${report.host.mountMethodLabel} | SELinux: ${report.host.selinuxMode}")
    appendLine("Meta-Module: ${report.metaModule.status.name} — ${metaSummaryLine(report.metaModule, en)}")
    appendLine("SUSFS: ${report.susfs.status.name} — ${susfsSummaryLine(report.susfs, en)}")
    if (report.susfs.enabledFeatures.isNotEmpty()) {
        appendLine("SUSFS Features: ${report.susfs.enabledFeatures.joinToString(", ")}")
    }
    report.items.forEach { item ->
        val det = if (item.detail.isNotBlank()) " (${item.detail})" else ""
        appendLine("${item.label}: ${item.value}$det")
    }
}
