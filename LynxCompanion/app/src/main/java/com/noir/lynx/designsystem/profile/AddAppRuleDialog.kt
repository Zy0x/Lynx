package com.noir.lynx.designsystem.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.AppInfo
import com.noir.lynx.data.AppProfileRule
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.rememberFluidFlingBehavior
import com.noir.lynx.ui.AppIconImage
import com.noir.lynx.ui.AppIconLoader

/**
 * AddAppRuleDialog — Material 3 Bottom Sheet for selecting an app to add automation rules.
 * Safe defaults: games start at 'performance' (never silent 'extreme'), default refresh rate, HUD off.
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
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current
    val haptic = LocalHapticFeedback.current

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

    LynxModalBottomSheet(
        title = "Pilih Aplikasi",
        subtitle = "Default aman: Performa · Bawaan Hz · HUD nonaktif",
        scrollableBody = false,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp, max = 560.dp)
                .imePadding()
        ) {
            LynxSearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Cari nama atau paket aplikasi...",
                accentColor = cs.primary
            )

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    Triple("ALL", "Semua", availableApps.size),
                    Triple("GAME", "Game", availableGameCount),
                    Triple("APP", "Aplikasi", availableRegularCount)
                ).forEach { (key, label, count) ->
                    val isSel = activeCategoryFilter == key
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeCategoryFilter = key
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSel) cs.primaryContainer.copy(alpha = 0.6f) else cs.surfaceContainerLow,
                        border = BorderStroke(0.8.dp, if (isSel) cs.primary.copy(alpha = 0.45f) else cs.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = label,
                                color = if (isSel) cs.primary else cs.onSurfaceVariant,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "$count",
                                color = if (isSel) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.7f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            when {
                filteredApps.isEmpty() && installedApps.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), color = cs.primary, strokeWidth = 2.dp)
                            Spacer(Modifier.height(8.dp))
                            Text("Memuat daftar aplikasi...", color = cs.onSurfaceVariant, fontSize = 12.sp)
                        }
                    }
                }
                availableApps.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 24.dp)) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = sem.safe, modifier = Modifier.size(28.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("Semua Aplikasi Terdaftar", color = cs.onSurface, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text("Seluruh aplikasi terpasang sudah memiliki aturan profil.", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                        }
                    }
                }
                filteredApps.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 24.dp)) {
                            Icon(Icons.Rounded.SearchOff, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(28.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("Aplikasi Tidak Ditemukan", color = cs.onSurface, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text("Coba kata kunci lain atau ubah filter kategori.", color = cs.onSurfaceVariant, fontSize = 11.5.sp)
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        flingBehavior = rememberFluidFlingBehavior(),
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(
                            count = filteredApps.size,
                            key = { filteredApps[it].packageName },
                            contentType = { "add_app_item" }
                        ) { i ->
                            val app = filteredApps[i]
                            val safeDefault = if (app.isGame) "performance" else defaultTargetProfile.takeIf { it != "extreme" } ?: "balance"

                            Surface(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val newRule = AppProfileRule(
                                        packageName = app.packageName,
                                        appName = app.label,
                                        targetProfile = safeDefault,
                                        enabled = true,
                                        targetRefreshRate = null,
                                        autoFloatingHud = false,
                                        isGame = app.isGame
                                    )
                                    onSelectApp(newRule)
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerLow,
                                border = BorderStroke(0.6.dp, cs.outlineVariant.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AppIconImage(
                                        packageName = app.packageName,
                                        modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = app.label,
                                                color = cs.onSurface,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (app.isGame) {
                                                Surface(
                                                    shape = RoundedCornerShape(5.dp),
                                                    color = cs.surfaceContainerHigh,
                                                    border = BorderStroke(0.5.dp, cs.outlineVariant.copy(alpha = 0.45f))
                                                ) {
                                                    Text(
                                                        text = "GAME",
                                                        color = cs.onSurfaceVariant,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = app.packageName,
                                            color = cs.onSurfaceVariant,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "Pilih",
                                        color = cs.primary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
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
