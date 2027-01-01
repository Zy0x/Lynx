package com.noir.lynx.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.data.AppInfo
import com.noir.lynx.data.PerAppGraphicsRule
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.feature.hud.ui.LynxPerAppPickerDialog

@Composable
fun GpuDisplayTabRow(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) = com.noir.lynx.feature.gpu.ui.GpuDisplayTabRow(selectedTab, onSelectTab, modifier)

/**
 * Pure Per-App Graphics Driver & Panel Refresh Rate Hub for GPU & Display.
 * Zygisk Unlocker v3, Device Spoofing, and Force Peak FPS have moved to Lynx Add-ons.
 */
@Composable
fun PerAppGraphicsHubCard(
    rules: List<PerAppGraphicsRule>,
    installedApps: List<AppInfo>,
    supportedRates: List<Int> = listOf(60),
    isAngleSupported: Boolean = true,
    isGameDriverSupported: Boolean = false,
    installedDriverPackages: List<String> = emptyList(),
    onSaveRule: (PerAppGraphicsRule) -> Unit,
    onDeleteRule: (String) -> Unit,
    isZygiskActive: Boolean? = null,
    onOpenUnlockerAddon: (() -> Unit)? = null,
    wrapInCard: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val cardAccent = colorScheme.primary
    var showAppPicker by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<PerAppGraphicsRule?>(null) }
    var pendingDeleteRule by remember { mutableStateOf<PerAppGraphicsRule?>(null) }

    val cardContent = @Composable {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (rules.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = BgSurfaceLowest,
                    border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = cardAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Belum ada aturan driver per-aplikasi. Atur Game Driver AOSP, ANGLE Vulkan, atau kunci refresh rate khusus di sini.",
                            color = colorScheme.onSurfaceVariant,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rules.forEach { rule ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = BgSurfaceLowest,
                            border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.75f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(cardAccent.copy(alpha = 0.12f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            AppIconImage(
                                                packageName = rule.packageName,
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = rule.appName.ifBlank { rule.packageName },
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = colorScheme.onSurface,
                                                softWrap = true
                                            )
                                            Text(
                                                text = rule.packageName,
                                                fontSize = 11.sp,
                                                color = colorScheme.onSurfaceVariant,
                                                softWrap = true
                                            )
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { editingRule = rule },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = localizedUiText("Edit Aturan"),
                                                tint = cardAccent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { pendingDeleteRule = rule },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = localizedUiText("Hapus Aturan"),
                                                tint = SemanticDanger,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp)
                                        .guardParentPagerSwipe()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val driverLabel = when (rule.driverType) {
                                        "game" -> "Game Driver"
                                        "prerelease" -> "Prerelease Driver"
                                        else -> "Bawaan Sistem"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (rule.driverType == "default") colorScheme.surfaceContainerHigh else colorScheme.primaryContainer,
                                        border = BorderStroke(
                                            0.6.dp,
                                            if (rule.driverType == "default") colorScheme.outlineVariant.copy(alpha = 0.7f) else cardAccent.copy(alpha = 0.45f)
                                        )
                                    ) {
                                        Text(
                                            text = driverLabel,
                                            color = if (rule.driverType == "default") colorScheme.onSurfaceVariant else colorScheme.onPrimaryContainer,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }

                                    if (rule.useAngle) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = colorScheme.primaryContainer,
                                            border = BorderStroke(0.6.dp, cardAccent.copy(alpha = 0.45f))
                                        ) {
                                            Text(
                                                text = "ANGLE Vulkan",
                                                color = colorScheme.onPrimaryContainer,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }

                                    if (rule.targetRefreshRate > 0) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = colorScheme.surfaceContainerHigh,
                                            border = BorderStroke(0.6.dp, colorScheme.outlineVariant.copy(alpha = 0.7f))
                                        ) {
                                            Text(
                                                text = "${rule.targetRefreshRate} Hz",
                                                color = colorScheme.onSurfaceVariant,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Surface(
                onClick = { showAppPicker = true },
                shape = RoundedCornerShape(12.dp),
                color = colorScheme.primaryContainer,
                border = BorderStroke(0.8.dp, cardAccent.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Tambah Aplikasi / Game",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onPrimaryContainer
                    )
                }
            }

            if (onOpenUnlockerAddon != null) {
                Surface(
                    onClick = onOpenUnlockerAddon,
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.75.dp, colorScheme.outlineVariant.copy(alpha = 0.75f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Extension,
                                contentDescription = null,
                                tint = cardAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "Butuh Zygisk Spoofer & Buka Limit FPS?",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = "Kini terpusat di Ekstensi Game → Game Unlocker & FPS Boost",
                                    fontSize = 11.sp,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }

    if (wrapInCard) {
        LynxCard(
            title = "Driver Grafis Per-Aplikasi",
            subtitle = "Konfigurasi Game Driver AOSP, ANGLE & Refresh Rate per judul",
            icon = Icons.Default.SportsEsports,
            accentColor = cardAccent,
            modifier = modifier
        ) {
            cardContent()
        }
    } else {
        Box(modifier = modifier.fillMaxWidth()) {
            cardContent()
        }
    }

    if (showAppPicker) {
        LynxPerAppPickerDialog(
            installedApps = installedApps,
            onDismiss = { showAppPicker = false },
            onSelectApp = { app ->
                showAppPicker = false
                val existing = rules.find { it.packageName == app.packageName }
                editingRule = existing ?: PerAppGraphicsRule(
                    packageName = app.packageName,
                    appName = app.label,
                    driverType = "game",
                    useAngle = false,
                    targetRefreshRate = 0
                )
            }
        )
    }

    pendingDeleteRule?.let { target ->
        LynxConfirmDialog(
            title = "Hapus Aturan Grafis?",
            message = "Konfigurasi driver AOSP & refresh rate untuk ${target.appName.ifBlank { target.packageName }} akan dikembalikan ke bawaan.",
            confirmLabel = "Hapus Aturan",
            isDestructive = true,
            accentColor = SemanticDanger,
            onConfirm = {
                onDeleteRule(target.packageName)
                pendingDeleteRule = null
            },
            onDismiss = { pendingDeleteRule = null }
        )
    }

    editingRule?.let { currentEdit ->
        var selectedDriver by remember { mutableStateOf(currentEdit.driverType) }
        var useAngle by remember { mutableStateOf(currentEdit.useAngle) }
        var selectedRefreshRate by remember { mutableStateOf(currentEdit.targetRefreshRate) }

        AlertDialog(
            onDismissRequest = { editingRule = null },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(cardAccent.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIconImage(
                            packageName = currentEdit.packageName,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }
                    Column {
                        Text(
                            "Konfigurasi Driver Per-App",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = currentEdit.appName.ifBlank { currentEdit.packageName },
                            fontSize = 11.5.sp,
                            color = cardAccent,
                            fontWeight = FontWeight.SemiBold,
                            softWrap = true
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .imePadding(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column {
                        Text("Tipe Driver GPU (AOSP)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                        val driverSubtitle = if (isGameDriverSupported) {
                            "Pilih varian driver GPU terdeteksi (${installedDriverPackages.joinToString(", ").ifBlank { "AOSP Driver" }})"
                        } else {
                            "Paket Game Driver eksternal tidak terpasang pada ROM ini."
                        }
                        Text(
                            driverSubtitle,
                            fontSize = 11.sp,
                            color = if (isGameDriverSupported) colorScheme.onSurfaceVariant else SemanticWarn,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        if (isGameDriverSupported) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(
                                    "default" to "Bawaan",
                                    "game" to "Game Driver",
                                    "prerelease" to "Prerelease"
                                ).forEach { (type, label) ->
                                    val isSel = selectedDriver == type
                                    Surface(
                                        onClick = { selectedDriver = type },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 44.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(
                                            if (isSel) 1.dp else 0.75.dp,
                                            if (isSel) cardAccent else colorScheme.outlineVariant.copy(alpha = 0.8f)
                                        )
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp)) {
                                            Text(
                                                text = label,
                                                fontSize = 11.sp,
                                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = BgSurfaceLowest,
                                border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Driver Bawaan Terkunci",
                                    color = colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

                    if (isAngleSupported) {
                        LynxSwitch(
                            label = "Translasi ANGLE (OpenGL → Vulkan)",
                            subLabel = "Rute panggilan GL melalui backend Vulkan berkecepatan tinggi",
                            checked = useAngle,
                            onCheckedChange = { useAngle = it }
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BgSurfaceLowest,
                            border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(0.65f)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Translasi ANGLE (OpenGL → Vulkan)", color = colorScheme.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("Tidak didukung pada OS/Hardware ini", color = SemanticWarn, fontSize = 11.sp)
                            }
                        }
                    }

                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f))

                    Column {
                        Text("Kunci Refresh Rate Layar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                        Text("Target frame rate panel saat game berada di layar depan", fontSize = 11.sp, color = colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
                        val refreshOptions = listOf(0 to "Bawaan") + supportedRates.map { it to "$it Hz" }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            refreshOptions.chunked(3).forEach { rowItems ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    rowItems.forEach { (hz, label) ->
                                        val isSel = selectedRefreshRate == hz
                                        Surface(
                                            onClick = { selectedRefreshRate = hz },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 44.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isSel) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                            border = BorderStroke(
                                                if (isSel) 1.dp else 0.75.dp,
                                                if (isSel) cardAccent else colorScheme.outlineVariant.copy(alpha = 0.8f)
                                            )
                                        ) {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                                                Text(
                                                    text = label,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (isSel) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                    }
                                    repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveRule(
                            currentEdit.copy(
                                driverType = selectedDriver,
                                useAngle = useAngle,
                                targetRefreshRate = selectedRefreshRate
                            )
                        )
                        editingRule = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = cardAccent,
                        contentColor = colorScheme.onPrimary
                    )
                ) {
                    Text("Simpan", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { editingRule = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Batal", color = colorScheme.onSurfaceVariant)
                }
            },
            containerColor = BgModalSheet
        )
    }
}
