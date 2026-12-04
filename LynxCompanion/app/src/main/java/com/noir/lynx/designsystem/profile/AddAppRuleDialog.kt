package com.noir.lynx.designsystem.profile

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.AppInfo
import com.noir.lynx.data.AppProfileRule
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.AppIconImage
import com.noir.lynx.ui.AppIconLoader

/**
 * AddAppRuleDialog — Material Design 3 App Selection & Registration Dialog.
 * Uses LynxSearchField, >= 48dp touch targets, >= 11sp typography, and imePadding.
 */
@Composable
fun AddAppRuleDialog(
    installedApps: List<AppInfo>,
    configuredRules: List<AppProfileRule>,
    defaultTargetProfile: String = "performance",
    onDismiss: () -> Unit,
    onSelectApp: (AppProfileRule) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val accent = MaterialTheme.colorScheme.primary

    var searchQuery by remember { mutableStateOf("") }
    var activeCategoryFilter by remember { mutableStateOf("ALL") }

    val configuredPkgs = remember(configuredRules) {
        configuredRules.map { it.packageName }.toSet()
    }

    val availableApps = remember(installedApps, configuredPkgs) {
        installedApps.filter { !configuredPkgs.contains(it.packageName) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }

    val availableGameCount = remember(availableApps) { availableApps.count { it.isGame } }
    val availableRegularCount = remember(availableApps) { availableApps.count { !it.isGame } }

    val q = searchQuery.trim().lowercase()
    val filteredApps = remember(availableApps, q, activeCategoryFilter) {
        availableApps.filter { app ->
            val matchQuery = q.isBlank() || app.label.lowercase().contains(q) || app.packageName.lowercase().contains(q)
            val matchCat = when (activeCategoryFilter) {
                "GAME" -> app.isGame
                "APP" -> !app.isGame
                else -> true
            }
            matchQuery && matchCat
        }
    }

    LaunchedEffect(availableApps) {
        val pkgs = availableApps.take(25).map { it.packageName }
        AppIconLoader.preload(context, pkgs)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = BgModalSheet,
            border = BorderStroke(
                0.8.dp,
                Brush.verticalGradient(
                    listOf(BorderGlass, BorderSubtle)
                )
            ),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 440.dp)
                .fillMaxHeight(0.84f)
                .heightIn(max = 680.dp)
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
            ) {
                // ── 1. Header (Icon + Title + 48dp Close) ──────────────
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BgElevated,
                            border = BorderStroke(0.6.dp, BorderSubtle),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Apps,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Pilih Aplikasi",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                if (availableApps.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = BgSurfaceLowest,
                                        border = BorderStroke(0.5.dp, BorderSubtle)
                                    ) {
                                        Text(
                                            text = "${filteredApps.size}",
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(1.dp))
                            Text(
                                text = "Pilih aplikasi untuk konfigurasi profil",
                                color = TextSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = com.noir.lynx.core.locale.localizedUiText("Tutup"),
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // ── 2. Standardized MD3 Search Field ───────────────────
                LynxSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Cari nama atau paket aplikasi...",
                    accentColor = accent
                )

                Spacer(Modifier.height(10.dp))

                // ── 3. Category Filter Chips (>= 44dp height) ──────────
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        Triple("ALL", "Semua" to availableApps.size, accent),
                        Triple("GAME", "Game" to availableGameCount, AccentOrange),
                        Triple("APP", "Aplikasi" to availableRegularCount, accent),
                    ).forEach { (key, meta, chipAccent) ->
                        val (label, count) = meta
                        val isSel = activeCategoryFilter == key
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activeCategoryFilter = key
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSel) chipAccent.copy(alpha = 0.16f) else BgSurfaceLowest,
                            border = BorderStroke(0.8.dp, if (isSel) chipAccent.copy(alpha = 0.55f) else BorderSubtle),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSel) chipAccent else TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "$count",
                                    color = if (isSel) chipAccent else TextTertiary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // ── 4. Virtualized App List / Empty State ──────────────
                if (filteredApps.isEmpty() && installedApps.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = accent,
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Memuat daftar aplikasi...",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                } else if (availableApps.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = AccentGreen,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Semua Aplikasi Terdaftar",
                                color = TextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Seluruh aplikasi terpasang telah memiliki konfigurasi profil.",
                                color = TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                } else if (filteredApps.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SearchOff,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Aplikasi Tidak Ditemukan",
                                color = TextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Coba gunakan kata kunci lain atau ubah filter kategori.",
                                color = TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                } else {
                    val addAppListState = rememberLazyListState()
                    LazyColumn(
                        state = addAppListState,
                        flingBehavior = rememberFluidFlingBehavior(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(
                            count = filteredApps.size,
                            key = { filteredApps[it].packageName },
                            contentType = { "add_app_item" }
                        ) { i ->
                            val app = filteredApps[i]

                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val newRule = AppProfileRule(
                                        packageName = app.packageName,
                                        appName = app.label,
                                        targetProfile = if (app.isGame) "extreme" else defaultTargetProfile,
                                        enabled = true,
                                        targetRefreshRate = if (app.isGame) 120 else null,
                                        autoFloatingHud = app.isGame,
                                        isGame = app.isGame
                                    )
                                    onSelectApp(newRule)
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = Color.Transparent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f).padding(end = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = BgSurfaceLowest,
                                            border = BorderStroke(0.6.dp, BorderSubtle),
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                AppIconImage(
                                                    packageName = app.packageName,
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = app.label,
                                                    color = TextPrimary,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                                if (app.isGame) {
                                                    Spacer(Modifier.width(6.dp))
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = AccentOrangeDim,
                                                        border = BorderStroke(0.6.dp, AccentOrange.copy(alpha = 0.4f))
                                                    ) {
                                                        Text(
                                                            text = "GAME",
                                                            color = AccentOrange,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(Modifier.height(1.5.dp))
                                            Text(
                                                text = app.packageName,
                                                color = TextSecondary,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Surface(
                                        shape = CircleShape,
                                        color = BgElevated,
                                        border = BorderStroke(0.6.dp, BorderGlass),
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Add,
                                                contentDescription = com.noir.lynx.core.locale.localizedUiText("Pilih"),
                                                tint = accent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (i < filteredApps.size - 1) {
                                HorizontalDivider(
                                    color = BorderSubtle,
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                            }
                        }
                    }
                }

                // ── 5. Manual Package Input Fallback ───────────────────
                val trimmedInput = searchQuery.trim()
                val isAlreadyConfigured = configuredPkgs.contains(trimmedInput)
                if (trimmedInput.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (isAlreadyConfigured) {
                                val existing = configuredRules.find { it.packageName == trimmedInput }
                                if (existing != null) {
                                    onSelectApp(existing)
                                }
                            } else {
                                val pkg = trimmedInput
                                val label = pkg.split(".").lastOrNull()?.replaceFirstChar { it.uppercase() } ?: pkg
                                val newRule = AppProfileRule(
                                    packageName = pkg,
                                    appName = label,
                                    targetProfile = defaultTargetProfile,
                                    enabled = true
                                )
                                onSelectApp(newRule)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isAlreadyConfigured) AccentOrangeDim else accent.copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, if (isAlreadyConfigured) AccentOrange.copy(alpha = 0.4f) else accent.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (isAlreadyConfigured) Icons.Default.Edit else Icons.Default.Add,
                                contentDescription = null,
                                tint = if (isAlreadyConfigured) AccentOrange else accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isAlreadyConfigured) "Buka Aturan Terdaftar: $trimmedInput" else "Konfigurasi Manual: $trimmedInput",
                                color = if (isAlreadyConfigured) AccentOrange else accent,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
