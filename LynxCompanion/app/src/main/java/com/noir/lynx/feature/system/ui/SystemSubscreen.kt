package com.noir.lynx.feature.system.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.data.AppProfileRule
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.card.LynxCard
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.controls.LynxToolsShortcutCard
import com.noir.lynx.feature.navigation.model.ToolsCategory
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.noir.lynx.designsystem.controls.LynxSegmentedTabRow
import com.noir.lynx.designsystem.controls.LynxSwitch
import com.noir.lynx.designsystem.controls.LynxTabItem
import com.noir.lynx.designsystem.controls.LynxTabPager
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.ui.*
import kotlinx.coroutines.launch

/**
 * Tab Row Material Design 3 untuk Subscreen 7: Subsystem & Deep Tunables.
 * 4 segmen mandiri (responsif scroll di layar sempit):
 * 0: Sistem (SELinux, Printk Silent, Android GSI Treble, Doze)
 * 1: Sysfs (Katalog pemindai node kernel, OEM, vendor, dan sysfs universal)
 * 2: Kernel (Pengelola skrip shell boot & penampil log dmesg ring buffer)
 * 3: Opsi Dev (Opsi pengembang & pemulihan OEM)
 */
@Composable
fun SystemTabRow(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf(
        LynxTabItem("Sistem", Icons.Default.Security),
        LynxTabItem("Sysfs", Icons.Default.Tune),
        LynxTabItem("Kernel", Icons.Default.Terminal),
        LynxTabItem("Opsi Dev", Icons.Default.DeveloperMode)
    )

    LynxSegmentedTabRow(
        tabs = tabs,
        selectedIndex = selectedTab,
        onSelect = onSelectTab,
        modifier = modifier
    )
}

/**
 * Konten Terpadu Subscreen Sistem & Deep Tunables yang dibagi menjadi 3 Tab Terfokus.
 */
@Composable
fun SystemSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    targetTab: Int = 0,
    onNavigateToTool: (String, String?) -> Unit = { _, _ -> },
    onOpenScriptsTab: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when (targetTab) {
            0 -> SystemGsiTabContent(
                uiState = uiState,
                viewModel = viewModel,
                onNavigateToTool = onNavigateToTool
            )
            1 -> DeepSysfsTabContent(uiState = uiState, viewModel = viewModel)
            2 -> KernelToolsTabContent(
                uiState = uiState,
                viewModel = viewModel,
                onNavigateToTool = onNavigateToTool,
                onOpenScriptsTab = onOpenScriptsTab
            )
            else -> SystemDevOptsTabContent(uiState = uiState, viewModel = viewModel)
        }
    }
}

/**
 * TAB 0: SISTEM & GSI
 * Menghadirkan pengaturan keamanan SELinux, Printk Suppressor, Perbaikan cerdas ROM GSI / Treble,
 * serta opsi pengembang dan daya sistem.
 */
@Composable
fun SystemGsiTabContent(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    onNavigateToTool: (String, String?) -> Unit = { _, _ -> }
) {
    var showPermissiveWarningDialog by remember { mutableStateOf(false) }

    // 1. Hero Status Framework & Keamanan OS
    SystemFrameworkHeroCard(
        uiState = uiState,
        onRefresh = { viewModel.refreshSystemFrameworkSummary(force = true) }
    )

    // 2. Keamanan & Penegakan Kernel (SELinux & Printk)
    KernelSecurityCard(
        uiState = uiState,
        onSetSelinux = { viewModel.setSelinuxMode(it) },
        onSetPrintkSilent = { viewModel.setPrintkSilent(it) },
        onShowWarningDialog = { showPermissiveWarningDialog = true }
    )

    // 3. Kompatibilitas Android GSI & Treble (QEMU Mainkeys, pintasan ART & Opsi Dev)
    GsiTrebleFrameworkCard(
        uiState = uiState,
        onSetForceShowNavbar = { viewModel.setForceShowNavbar(it) },
        onRunDexopt = { onNavigateToTool(ToolsCategory.MAINTENANCE.id, "art_manager") },
        onClearDexoptOutput = { viewModel.clearDexoptOutput() },
        onOpenDevOptsTab = { viewModel.selectSystemTab(3) }
    )

    // 4. Pintasan ke Lab Baterai (Uji Doze Deep Sleep terpusat di Alat)
    LynxToolsShortcutCard(
        title = "Uji tidur dalam (Doze)",
        subtitle = "Pengujian siaga & konsumsi layar mati dipusatkan di Alat → Lab baterai & daya.",
        icon = Icons.Default.BatteryChargingFull,
        onClick = { onNavigateToTool(ToolsCategory.BATTERY_LAB.id, null) }
    )

    // Modal Peringatan Cyberpunk Beralih ke Permissive
    if (showPermissiveWarningDialog) {
        LynxConfirmDialog(
            title = "Peringatan Keamanan SELinux",
            message = "Mengubah SELinux ke mode Permissive menonaktifkan penegakan akses wajib Android sehingga perlindungan partisi sistem terhadap eksploitasi menurun.\n\nApakah Anda yakin ingin melanjutkan?",
            confirmLabel = "Tetap Ubah ke Permissive",
            icon = Icons.Default.WarningAmber,
            isDestructive = true,
            accentColor = SemanticDanger,
            onConfirm = {
                showPermissiveWarningDialog = false
                viewModel.setSelinuxMode(false)
            },
            onDismiss = { showPermissiveWarningDialog = false }
        )
    }
}

/**
 * 1. Hero Status Framework & Keamanan OS
 */
@Composable
fun SystemFrameworkHeroCard(
    uiState: LynxUiState,
    onRefresh: () -> Unit
) {
    val fw = uiState.systemFramework
    val isEnforcing = uiState.selinuxMode.equals("Enforcing", ignoreCase = true)
    val isTreble = fw.frameworkType.contains("Treble", ignoreCase = true) || fw.frameworkType.contains("GSI", ignoreCase = true)
    val isDmVerityEnforcing = fw.partitionProtection.contains("Aktif", ignoreCase = true) || fw.partitionProtection.contains("Enforcing", ignoreCase = true)
    val primaryAccent = MaterialTheme.colorScheme.primary

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header Row: Status Indicator & Refresh Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Surface(shape = CircleShape, color = primaryAccent.copy(alpha = 0.22f), modifier = Modifier.size(10.dp)) {}
                        Surface(shape = CircleShape, color = primaryAccent, modifier = Modifier.size(5.dp)) {}
                    }
                    Text(
                        text = "Framework Android & OS",
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val seColor = if (isEnforcing) SemanticSafe else SemanticWarn
                    Surface(
                        shape = CircleShape,
                        color = seColor.copy(alpha = 0.12f),
                        border = BorderStroke(0.6.dp, seColor.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = if (isEnforcing) "SELinux Enforcing" else "SELinux Permissive",
                            color = seColor,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }

                    if (fw.isLoading) {
                        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = primaryAccent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        }
                    } else {
                        IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Refresh, com.noir.lynx.core.locale.localizedUiText("Segarkan"), tint = primaryAccent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Main Android Version & Framework Hero
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = primaryAccent.copy(alpha = 0.12f),
                    border = BorderStroke(0.8.dp, primaryAccent.copy(alpha = 0.30f)),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Android,
                            contentDescription = null,
                            tint = primaryAccent,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Android ${fw.androidVersion.ifBlank { android.os.Build.VERSION.RELEASE }}",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "API Level ${if (fw.apiLevel > 0) fw.apiLevel else android.os.Build.VERSION.SDK_INT} • Build ${android.os.Build.ID}",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // 4-Bento Telemetry Tiles (2x2 Grid)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Tile 1: Tipe Framework
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Default.Layers, null, tint = primaryAccent, modifier = Modifier.size(13.dp))
                                Text("FRAMEWORK", color = TextTertiary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = fw.frameworkType.ifBlank { if (isTreble) "Project Treble" else "Stock Vendor" },
                                color = TextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Tile 2: Partisi dm-verity
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            val dmColor = if (isDmVerityEnforcing) SemanticSafe else SemanticWarn
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Default.VerifiedUser, null, tint = dmColor, modifier = Modifier.size(13.dp))
                                Text("DM-VERITY", color = TextTertiary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = fw.partitionProtection.ifBlank { "Terproteksi" },
                                color = dmColor,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Tile 3: Status Akses SELinux
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            val seTileColor = if (isEnforcing) SemanticSafe else SemanticWarn
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Default.Security, null, tint = seTileColor, modifier = Modifier.size(13.dp))
                                Text("SELINUX", color = TextTertiary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = if (isEnforcing) "Enforcing (Aman)" else "Permissive (Bypass)",
                                color = seTileColor,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Tile 4: Status Kesiapan Kernel & Sistem
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Default.CheckCircle, null, tint = primaryAccent, modifier = Modifier.size(13.dp))
                                Text("STATUS OS", color = TextTertiary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = if (isTreble) "Treble Siap Tuning" else "OS Vendor Stabil",
                                color = TextPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Bottom System Integrity Banner
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.6.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = primaryAccent,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Framework dan partisi sistem siap untuk kontrol SELinux, peredam log printk, dan kompatibilitas GSI.",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * 2. Keamanan & Penegakan Kernel (SELinux & Printk)
 */
@Composable
fun KernelSecurityCard(
    uiState: LynxUiState,
    onSetSelinux: (Boolean) -> Unit,
    onSetPrintkSilent: (Boolean) -> Unit,
    onShowWarningDialog: () -> Unit
) {
    val isEnforcing = uiState.selinuxMode.equals("Enforcing", ignoreCase = true)
    val primary = MaterialTheme.colorScheme.primary

    LynxCard(
        title = "Mode SELinux & Keamanan Kernel",
        icon = Icons.Default.Shield,
        accentColor = primary
    ) {
        // SELinux switch via LynxSwitch
        LynxSwitch(
            label = "Penegakan Akses SELinux",
            subLabel = if (isEnforcing) {
                "Enforcing: Kebijakan akses wajib Android aktif melindungi partisi sistem dari modifikasi proses tidak sah."
            } else {
                "Permissive: SELinux mengizinkan seluruh modul root berjalan tanpa batasan kebijakan keamanan (Akses Bebas)."
            },
            checked = isEnforcing,
            onCheckedChange = { willEnforce ->
                if (!willEnforce) {
                    onShowWarningDialog()
                } else {
                    onSetSelinux(true)
                }
            }
        )

        HorizontalDivider(
            color = BorderGlass.copy(alpha = 0.5f),
            thickness = 0.6.dp,
            modifier = Modifier.padding(vertical = 10.dp)
        )

        // Peredam Log Konsol Kernel (Printk Silent) via LynxSwitch
        LynxSwitch(
            label = "Peredam Log Konsol Kernel (Printk Silent)",
            subLabel = "Meredam pencatatan log debug konsol kernel (0 0 0 0) saat sistem berjalan. Mencegah CPU sering terbangun dari Deep Sleep dan menghemat baterai standby.",
            checked = uiState.isPrintkSilent,
            onCheckedChange = onSetPrintkSilent
        )
    }
}

/**
 * 3. Kompatibilitas Android GSI & Treble (QEMU Mainkeys, Speed-Profile Dexopt, & Pintasan Opsi Dev)
 */
@Composable
fun GsiTrebleFrameworkCard(
    uiState: LynxUiState,
    onSetForceShowNavbar: (Boolean) -> Unit,
    onRunDexopt: () -> Unit,
    onClearDexoptOutput: () -> Unit,
    onOpenDevOptsTab: () -> Unit = {}
) {
    val primary = MaterialTheme.colorScheme.primary
    LynxCard(
        title = "Framework GSI & Kompatibilitas Treble",
        subtitle = "Penyetelan bilah navigasi, kompilasi ART Ahead-Of-Time (AOT) & pintasan Opsi Dev.",
        icon = Icons.Default.Layers,
        accentColor = primary
    ) {
        // Bilah Navigasi Layar (QEMU Mainkeys) via LynxSwitch
        LynxSwitch(
            label = "Paksa Bilah Navigasi Layar (QEMU Mainkeys)",
            subLabel = "Mengontrol kemunculan tombol navigasi software (Back, Home, Recents) pada ROM GSI. Memperbaiki tombol navigasi yang hilang atau dobel.",
            checked = uiState.forceShowNavbar,
            onCheckedChange = onSetForceShowNavbar
        )

        HorizontalDivider(
            color = BorderGlass.copy(alpha = 0.5f),
            thickness = 0.6.dp,
            modifier = Modifier.padding(vertical = 10.dp)
        )

        // Pintasan ke Kompilasi ART Lengkap di Halaman Alat (Single Source of Truth)
        Text(
            text = "Kompilasi Aplikasi (ART / Dexopt)",
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Pemilihan mode lengkap (speed-profile, speed, everything, reset) dan daftar per-aplikasi kini terpusat di Alat → Pemeliharaan Sistem.",
            color = TextSecondary,
            fontSize = 11.sp,
            lineHeight = 15.sp
        )

        Spacer(Modifier.height(10.dp))

        Button(
            onClick = onRunDexopt,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = primary.copy(alpha = 0.14f),
                contentColor = primary
            ),
            border = BorderStroke(0.8.dp, primary.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Icon(Icons.Default.Bolt, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("Buka Kompilasi ART di Alat", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        }

        uiState.lastDexoptOutput?.let { out ->
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.8.dp, primary.copy(alpha = 0.30f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Terminal, null, tint = primary, modifier = Modifier.size(14.dp))
                            Text("OUTPUT LOG DEXOPT", color = primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = onClearDexoptOutput, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Close, com.noir.lynx.core.locale.localizedUiText("Tutup Log"), tint = TextTertiary, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = out,
                        color = primary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
            }
        }

        HorizontalDivider(
            color = BorderGlass.copy(alpha = 0.5f),
            thickness = 0.6.dp,
            modifier = Modifier.padding(vertical = 10.dp)
        )

        // Single-Source-of-Truth Pintasan ke Tab Opsi Dev (Animasi Desimal, Blur & Phantom Guard)
        Surface(
            onClick = onOpenDevOptsTab,
            shape = RoundedCornerShape(12.dp),
            color = BgSurfaceLowest,
            border = BorderStroke(0.6.dp, BorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Animasi UI, Blur & Phantom Process",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Kontrol presisi 2 desimal (via ikon pensil) & baseline OEM terpusat di Tab Opsi Dev.",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Opsi Dev",
                        color = primary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * 5. Diagnostik Daya & Doze Subsystem (Uji Doze Deep Sleep)
 */
@Composable
fun DozePowerDiagnosticCard(
    onTriggerDoze: () -> Unit,
    onUnforceDoze: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val snackbarHostState = LocalLynxSnackbar.current
    val scope = rememberCoroutineScope()
    val primary = MaterialTheme.colorScheme.primary
    var lastStatusMessage by remember { mutableStateOf<String?>(null) }
    var lastStatusIsIdle by remember { mutableStateOf(false) }

    LynxCard(
        title = "Diagnostik Daya & Doze Subsystem",
        subtitle = "Pengujian status tidur lelap Android (Doze) untuk mengevaluasi efisiensi baterai.",
        icon = Icons.Default.Bedtime,
        accentColor = primary
    ) {
        Text(
            text = "Pengujian status tidur lelap Android (Doze) untuk memastikan konsumsi baterai standby saat layar mati berada dalam tingkat paling efisien.",
            color = TextSecondary,
            fontSize = 11.sp,
            lineHeight = 15.sp
        )

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = {
                    onTriggerDoze()
                    val feedback = "Perintah Doze Deep Sleep (force-idle) dikirim ke sistem."
                    lastStatusMessage = feedback
                    lastStatusIsIdle = true
                    scope.launch {
                        snackbarHostState?.showSnackbar(com.noir.lynx.core.locale.localizeUiText(context, feedback))
                    }
                },
                shape = RoundedCornerShape(10.dp),
                color = primary.copy(alpha = 0.14f),
                border = BorderStroke(0.8.dp, primary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 52.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.Bedtime, null, tint = primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("Paksa Deep Sleep", color = primary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("dumpsys force-idle", color = primary.copy(alpha = 0.85f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            Surface(
                onClick = {
                    onUnforceDoze()
                    val feedback = "Status Doze dipulihkan ke mode normal (unforce)."
                    lastStatusMessage = feedback
                    lastStatusIsIdle = false
                    scope.launch {
                        snackbarHostState?.showSnackbar(com.noir.lynx.core.locale.localizeUiText(context, feedback))
                    }
                },
                shape = RoundedCornerShape(10.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(0.8.dp, BorderSubtle),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 52.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.Restore, null, tint = TextPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("Pulihkan Normal", color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("dumpsys unforce", color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        lastStatusMessage?.let { statusMsg ->
            Spacer(Modifier.height(10.dp))
            val bannerColor = if (lastStatusIsIdle) SemanticWarn else SemanticSafe
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = bannerColor.copy(alpha = 0.12f),
                border = BorderStroke(0.7.dp, bannerColor.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (lastStatusIsIdle) Icons.Default.Bedtime else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = bannerColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = statusMsg,
                        color = TextPrimary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

private fun com.noir.lynx.data.DeepTunable.matchesPrimarySysfsGroup(group: String): Boolean {
    val c = category.lowercase()
    return when (group) {
        "CPU / Penjadwal" -> c.contains("cpu") || c.contains("ppm") || c.contains("penjadwal") || c.contains("scheduler") || c.contains("interconnect") || c.contains("bus")
        "RAM / VM" -> c.contains("ram") || c.contains("memory") || c.contains("memori") || c.contains("vm")
        "GPU & Grafis" -> c.contains("gpu") || c.contains("grafis") || c.contains("graphics")
        "Storage / I/O" -> c.contains("storage") || c.contains("i/o") || c.contains("penyimpanan") || c.contains("block")
        "Jaringan & Daya" -> c.contains("net") || c.contains("jaringan") || c.contains("tcp") || c.contains("ping") || c.contains("power") || c.contains("thermal") || c.contains("daya") || c.contains("baterai")
        else -> false
    }
}

private fun com.noir.lynx.data.DeepTunable.matchesDeepCategoryFilter(filter: String): Boolean = when (filter) {
    "Semua" -> true
    "CPU / Penjadwal", "RAM / VM", "GPU & Grafis", "Storage / I/O", "Jaringan & Daya" -> matchesPrimarySysfsGroup(filter)
    "Sistem & Lain" -> !matchesPrimarySysfsGroup("CPU / Penjadwal") &&
        !matchesPrimarySysfsGroup("RAM / VM") &&
        !matchesPrimarySysfsGroup("GPU & Grafis") &&
        !matchesPrimarySysfsGroup("Storage / I/O") &&
        !matchesPrimarySysfsGroup("Jaringan & Daya")
    else -> category.equals(filter, ignoreCase = true)
}

/**
 * TAB 1: DEEP SYSFS TUNABLES
 * Mesin pemindai adaptif universal untuk seluruh parameter kernel, OEM, vendor, dan sysfs
 * yang tidak dihadirkan di halaman-halaman tuning khusus lainnya.
 */
@Composable
fun DeepSysfsTabContent(
    uiState: LynxUiState,
    viewModel: LynxViewModel
) {
    var manualNodePath by remember { mutableStateOf("") }
    var showManualNodeDialog by remember { mutableStateOf(false) }
    var maxVisibleItems by remember { mutableIntStateOf(25) }
    var deepSearchQuery by remember { mutableStateOf("") }
    var activeCategoryFilter by remember { mutableStateOf("Semua") }

    val totalNodes = uiState.deepTunables.size
    val writableCount = remember(uiState.deepTunables) { uiState.deepTunables.count { it.writable } }
    val readOnlyCount = remember(uiState.deepTunables) { uiState.deepTunables.count { !it.writable } }

    val primaryAccent = MaterialTheme.colorScheme.primary

    // 1. Scanner Hero Bento Card
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = primaryAccent.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, primaryAccent.copy(alpha = 0.30f)),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = primaryAccent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Katalog Sysfs Dinamis Universal",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Menampung parameter kernel & vendor lanjutan yang tidak ada di halaman tuning khusus.",
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // 4-Tile Bento Telemetry Grid (2x2 for 360dp clarity)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Tile 1: Total Node
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "TOTAL NODE",
                                color = TextTertiary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "$totalNodes",
                                color = primaryAccent,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    // Tile 2: Dapat Diubah (R/W)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "DAPAT DIUBAH",
                                color = TextTertiary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "$writableCount",
                                color = SemanticSafe,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Tile 3: Terproteksi (R/O)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "HANYA BACA",
                                color = TextTertiary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "$readOnlyCount",
                                color = TextSecondary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }

                    // Tile 4: Filter Aktif
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "KATEGORI",
                                color = TextTertiary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (activeCategoryFilter == "Semua") "Semua" else activeCategoryFilter,
                                color = primaryAccent,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Action Buttons: Scan + Manual Node Inspector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { viewModel.runDeepScan() },
                    enabled = !uiState.isDeepScanning,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = primaryAccent.copy(alpha = 0.16f),
                        contentColor = primaryAccent,
                        disabledContainerColor = BgSurfaceLowest,
                        disabledContentColor = TextTertiary
                    ),
                    border = BorderStroke(0.8.dp, if (!uiState.isDeepScanning) primaryAccent.copy(alpha = 0.42f) else BorderSubtle),
                    modifier = Modifier
                        .weight(1.5f)
                        .heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    if (uiState.isDeepScanning) {
                        CircularProgressIndicator(
                            color = primaryAccent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Memindai...", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (uiState.deepTunables.isEmpty()) "Pindai Sysfs" else "Pindai Ulang",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                OutlinedButton(
                    onClick = { showManualNodeDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = BgSurfaceLowest,
                        contentColor = TextPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.Terminal, null, tint = primaryAccent, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Uji Path", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                }
            }
        }
    }

    // Rendered Manual Node Inspection Result Card
    uiState.manualInspectResult?.let { manualNode ->
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = primaryAccent.copy(alpha = 0.08f),
            border = BorderStroke(0.8.dp, primaryAccent.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Terminal, null, tint = primaryAccent, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Hasil Pemeriksaan Path Manual",
                        color = primaryAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(
                    onClick = { viewModel.clearManualInspectResult() },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Tutup Hasil"),
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        DeepTunableItemCard(
            tunable = manualNode,
            onApply = { path, value -> viewModel.applyDeepTunable(path, value) }
        )
    }

    if (uiState.deepTunables.isNotEmpty()) {
        // Dynamic Category Counts (100% partition: Semua == sum of the 5 specific groups)
        val categories = remember(uiState.deepTunables) {
            listOf(
                Triple("Semua", Icons.Default.Tune, uiState.deepTunables.size),
                Triple("CPU / Penjadwal", Icons.Default.Memory, uiState.deepTunables.count { it.matchesDeepCategoryFilter("CPU / Penjadwal") }),
                Triple("RAM / VM", Icons.Default.Storage, uiState.deepTunables.count { it.matchesDeepCategoryFilter("RAM / VM") }),
                Triple("Storage / I/O", Icons.Default.SdStorage, uiState.deepTunables.count { it.matchesDeepCategoryFilter("Storage / I/O") }),
                Triple("Jaringan & Daya", Icons.Default.Wifi, uiState.deepTunables.count { it.matchesDeepCategoryFilter("Jaringan & Daya") }),
                Triple("Sistem & Lain", Icons.Default.Bolt, uiState.deepTunables.count { it.matchesDeepCategoryFilter("Sistem & Lain") })
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categories.chunked(2).forEach { chunk ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    chunk.forEach { (catName, catIcon, count) ->
                        val isSel = activeCategoryFilter == catName
                        Surface(
                            onClick = {
                                activeCategoryFilter = catName
                                maxVisibleItems = 25
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSel) primaryAccent.copy(alpha = 0.14f) else BgSurfaceLowest,
                            border = BorderStroke(if (isSel) 1.dp else 0.8.dp, if (isSel) primaryAccent.copy(alpha = 0.50f) else BorderSubtle),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)
                            ) {
                                Icon(
                                    imageVector = catIcon,
                                    contentDescription = null,
                                    tint = if (isSel) primaryAccent else TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "$catName ($count)",
                                    color = if (isSel) primaryAccent else TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (chunk.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        // 3. Daftar Kartu Sysfs yang Difilter (Shared filter helper)
        val displayedTunables = remember(uiState.deepTunables, deepSearchQuery, activeCategoryFilter) {
            uiState.deepTunables.filter { tunable ->
                val matchesCat = tunable.matchesDeepCategoryFilter(activeCategoryFilter)
                val matchesSearch = deepSearchQuery.isBlank() ||
                    tunable.name.contains(deepSearchQuery, ignoreCase = true) ||
                    tunable.rawName.contains(deepSearchQuery, ignoreCase = true) ||
                    tunable.desc.contains(deepSearchQuery, ignoreCase = true) ||
                    tunable.path.contains(deepSearchQuery, ignoreCase = true) ||
                    tunable.help.contains(deepSearchQuery, ignoreCase = true)

                matchesCat && matchesSearch
            }
        }

        // 4. Kolom Pencarian Cerdas & Info Counter
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            LynxSearchField(
                value = deepSearchQuery,
                onValueChange = {
                    deepSearchQuery = it
                    maxVisibleItems = 25
                },
                placeholder = "Cari nama parameter, path, atau deskripsi..."
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Menampilkan ${displayedTunables.size} dari ${uiState.deepTunables.size} parameter",
                    color = TextTertiary,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )

                if (deepSearchQuery.isNotEmpty() || activeCategoryFilter != "Semua") {
                    Surface(
                        onClick = {
                            deepSearchQuery = ""
                            activeCategoryFilter = "Semua"
                            maxVisibleItems = 25
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = primaryAccent.copy(alpha = 0.12f),
                        border = BorderStroke(0.6.dp, primaryAccent.copy(alpha = 0.30f)),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "Reset Filter",
                                color = primaryAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        if (displayedTunables.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.8.dp, BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Default.SearchOff, null, tint = TextSecondary, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Tidak ada parameter yang cocok dengan kriteria",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Coba ubah kata kunci pencarian atau ganti filter kategori.",
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            deepSearchQuery = ""
                            activeCategoryFilter = "Semua"
                        },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.8.dp, primaryAccent.copy(alpha = 0.45f)),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Reset Pencarian", color = primaryAccent, fontSize = 11.5.sp)
                    }
                }
            }
        } else {
            val itemsToShow = displayedTunables.take(maxVisibleItems)
            for (tunable in itemsToShow) {
                DeepTunableItemCard(
                    tunable = tunable,
                    onApply = { path, value -> viewModel.applyDeepTunable(path, value) }
                )
            }

            if (displayedTunables.size > maxVisibleItems) {
                Surface(
                    onClick = { maxVisibleItems += 30 },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.8.dp, BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .heightIn(min = 48.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(vertical = 12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ExpandMore, null, tint = primaryAccent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Muat Lebih Banyak (${displayedTunables.size - maxVisibleItems} tersisa)",
                                color = primaryAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    } else if (!uiState.isDeepScanning) {
        // Empty State saat belum memindai
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.8.dp, BorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = primaryAccent.copy(alpha = 0.12f),
                    modifier = Modifier.size(52.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Explore, null, tint = primaryAccent, modifier = Modifier.size(28.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Katalog Sysfs Belum Dipindai",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Sentuh tombol 'Pindai Sysfs' di atas untuk mendeteksi seluruh parameter kernel, OEM, dan vendor yang tersedia secara adaptif di perangkat Anda.",
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 16.sp
                )
            }
        }
    }

    // Modal Uji Node Manual (dengan preset cepat)
    if (showManualNodeDialog) {
        val quickPresets = listOf(
            "/proc/sys/vm/swappiness",
            "/proc/sys/kernel/sched_rt_runtime_us",
            "/sys/block/mmcblk0/queue/read_ahead_kb",
            "/sys/devices/system/cpu/cpu0/cpufreq/scaling_governor"
        )

        AlertDialog(
            onDismissRequest = { showManualNodeDialog = false },
            containerColor = BgModalSheet,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Terminal, null, tint = primaryAccent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Uji Path Node Sysfs / Procfs", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                ) {
                    Text(
                        text = "Ketik path node kernel lengkap untuk diperiksa dan diubah langsung oleh Lynx Engine:",
                        color = TextSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    OutlinedTextField(
                        value = manualNodePath,
                        onValueChange = { manualNodePath = it },
                        placeholder = { Text("/proc/sys/... atau /sys/...", fontSize = 11.sp, color = TextTertiary) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            color = TextPrimary
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = primaryAccent,
                            unfocusedBorderColor = BorderSubtle,
                            focusedContainerColor = BgSurfaceLowest,
                            unfocusedContainerColor = BgSurfaceLowest
                        )
                    )

                    Spacer(Modifier.height(12.dp))

                    Text(
                        text = "Preset Cepat:",
                        color = TextTertiary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))

                    quickPresets.forEach { preset ->
                        Surface(
                            onClick = { manualNodePath = preset },
                            shape = RoundedCornerShape(8.dp),
                            color = BgSurfaceLowest,
                            border = BorderStroke(0.6.dp, BorderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .heightIn(min = 48.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = preset,
                                    color = primaryAccent,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (manualNodePath.isNotBlank()) {
                            viewModel.inspectManualNode(manualNodePath.trim())
                            manualNodePath = ""
                            showManualNodeDialog = false
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primaryAccent, contentColor = MaterialTheme.colorScheme.onPrimary),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Periksa Node", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showManualNodeDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Tutup", color = TextSecondary)
                }
            }
        )
    }
}

/**
 * TAB 2: ALAT KERNEL & LOG
 * Mengintegrasikan:
 * 1. Hero Identitas Kernel & Status Crash
 * 2. Utilitas Pemeliharaan 1-Sentuh
 * 3. Pengelola Skrip Shell & Boot Kustom
 * 4. Konsol Log Kernel Ring Buffer (dmesg)
 */
@Composable
fun KernelToolsTabContent(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    onNavigateToTool: (String, String?) -> Unit = { _, _ -> },
    onOpenScriptsTab: (Int) -> Unit = {}
) {
    // 1. Hero Identitas Kernel & Status Crash
    KernelIdentityHeroCard(
        uiState = uiState,
        onRefresh = { viewModel.refreshKernelSummary() }
    )

    Spacer(Modifier.height(10.dp))

    // 1b. Live Sol-Kernel Shield, Touch Watchdog & ZRAM Dual-Comp Hub
    SolKernelTelemetryCard()

    Spacer(Modifier.height(10.dp))

    // 2. Pintasan ke Pemeliharaan Sistem (single source of truth di Alat)
    LynxToolsShortcutCard(
        title = "Pemeliharaan Sistem",
        subtitle = "FSTRIM, rapikan RAM, restart audio/media, bersihkan log & reset parameter kernel.",
        icon = Icons.Default.Build,
        onClick = { onNavigateToTool(ToolsCategory.MAINTENANCE.id, null) }
    )

    Spacer(Modifier.height(10.dp))

    // 3. Pintasan ke Skrip & Proses (single source of truth di Alat)
    LynxToolsShortcutCard(
        title = "Skrip Root & Proses",
        subtitle = "Kelola skrip shell boot kustom, inspektor proses CPU & verifikasi node sysfs.",
        icon = Icons.Default.Code,
        onClick = { onOpenScriptsTab(0) }
    )

    Spacer(Modifier.height(10.dp))

    // 4. Pintasan ke Pusat Log & Diagnostik (single source of truth di Alat)
    LynxToolsShortcutCard(
        title = "Pusat Log & Diagnostik",
        subtitle = "Catatan kernel (dmesg) real-time, crash/ANR, logcat & ekspor arsip .zip lengkap.",
        icon = Icons.Default.Terminal,
        onClick = { onNavigateToTool(ToolsCategory.LOG_CENTER.id, null) }
    )
}

/**
 * 1. Hero Identitas Kernel & Status Crash
 * Dilengkapi Bento Telemetri 4-Tile, Status Crash PStore/Ramoops, dan Grid Kapabilitas Seimbang tanpa gesture trap.
 */
@Composable
fun KernelIdentityHeroCard(
    uiState: LynxUiState,
    onRefresh: () -> Unit
) {
    val summary = uiState.kernelSummary
    val primaryAccent = MaterialTheme.colorScheme.primary

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header Row: Status Indicator & Refresh Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = primaryAccent.copy(alpha = 0.14f),
                        border = BorderStroke(0.8.dp, primaryAccent.copy(alpha = 0.30f)),
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.DeveloperBoard,
                                contentDescription = null,
                                tint = primaryAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Column {
                        Text(
                            text = "Identitas Kernel & Stabilitas Crash",
                            color = TextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = summary.kernelRelease.ifBlank { System.getProperty("os.version") ?: "Linux Kernel" },
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (summary.isLoading) {
                        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                color = primaryAccent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.Refresh, com.noir.lynx.core.locale.localizedUiText("Segarkan Ringkasan"), tint = primaryAccent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // 4-Tile Bento Telemetry Grid (2x2 for 360dp clarity)
            val kernelVerShort = remember(summary.kernelRelease) {
                summary.kernelRelease.substringBefore("-").ifBlank { "Linux" }
            }
            val compilerShort = remember(summary.compiler) {
                when {
                    summary.compiler.contains("Clang", true) -> "CLANG"
                    summary.compiler.contains("GCC", true) -> "GCC"
                    else -> summary.architecture.ifBlank { "ARM64" }.uppercase()
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Tile 1: Versi Kernel
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "VERSI KERNEL",
                                color = TextTertiary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = kernelVerShort,
                                color = primaryAccent,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Tile 2: Status Crash
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "STATUS CRASH",
                                color = TextTertiary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (summary.hasPanicLog) "PANIC" else "STABIL",
                                color = if (summary.hasPanicLog) SemanticDanger else SemanticSafe,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Tile 3: Uptime (full text without arbitrary truncation)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "UPTIME",
                                color = TextTertiary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = summary.uptimeFormatted.ifBlank { "Aktif" },
                                color = TextPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Tile 4: Kompilator
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = BgSurfaceLowest,
                        border = BorderStroke(0.6.dp, BorderSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "KOMPILATOR",
                                color = TextTertiary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = compilerShort,
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Crash & Panic Status Bar
            val panicColor = if (summary.hasPanicLog) SemanticDanger else SemanticSafe
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = panicColor.copy(alpha = 0.10f),
                border = BorderStroke(
                    0.6.dp,
                    panicColor.copy(alpha = 0.30f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (summary.hasPanicLog) Icons.Default.Warning else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = panicColor,
                        modifier = Modifier.size(17.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = summary.panicStatus,
                            color = panicColor,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (summary.hasPanicLog) {
                                "Ditemukan log ramoops/last_kmsg di pstore. Periksa dmesg untuk analisis."
                            } else {
                                "PStore & console-ramoops bersih, kernel berjalan tanpa kegagalan kritis."
                            },
                            color = TextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                }
            }

            // Capability Badges (Grid 2-Kolom Seimbang TANPA horizontalScroll)
            if (summary.capabilities.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    summary.capabilities.chunked(2).forEach { chunk ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            chunk.forEach { badge ->
                                Surface(
                                    shape = CircleShape,
                                    color = BgSurfaceLowest,
                                    border = BorderStroke(
                                        0.6.dp,
                                        if (badge.isSupported) primaryAccent.copy(alpha = 0.30f) else BorderSubtle
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(vertical = 7.dp, horizontal = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (badge.isSupported) Icons.Default.Check else Icons.Default.Close,
                                            contentDescription = null,
                                            tint = if (badge.isSupported) primaryAccent else TextTertiary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = badge.label,
                                            color = if (badge.isSupported) primaryAccent else TextTertiary,
                                            fontSize = 11.sp,
                                            fontWeight = if (badge.isSupported) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (chunk.size < 2) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class MaintenanceToolItem(
    val id: String,
    val title: String,
    val desc: String,
    val icon: ImageVector,
    val accent: Color
)

/**
 * 2. Utilitas Pemeliharaan 1-Sentuh
 */
@Composable
fun KernelQuickMaintenanceCard(
    uiState: LynxUiState,
    onAction: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var pendingConfirmToolId by remember { mutableStateOf<String?>(null) }

    when (pendingConfirmToolId) {
        "restart_audioserver" -> {
            LynxConfirmDialog(
                title = "Restart Audioserver?",
                message = "Layanan audio Android akan dimuat ulang untuk mengatasi lag atau glitch suara. Pemutaran media atau panggilan suara dapat terjeda sesaat.",
                confirmLabel = "Restart Audioserver",
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                onConfirm = {
                    pendingConfirmToolId = null
                    onAction("restart_audioserver")
                },
                onDismiss = { pendingConfirmToolId = null }
            )
        }
        "flush_logs" -> {
            LynxConfirmDialog(
                title = "Bersihkan Buffer Log?",
                message = "Seluruh riwayat log kernel (dmesg) dan buffer logcat saat ini akan dikosongkan. Tindakan ini tidak dapat dibatalkan.",
                confirmLabel = "Flush Buffer Log",
                icon = Icons.Default.LayersClear,
                isDestructive = true,
                onConfirm = {
                    pendingConfirmToolId = null
                    onAction("flush_logs")
                },
                onDismiss = { pendingConfirmToolId = null }
            )
        }
        "reset_to_stock" -> {
            LynxConfirmDialog(
                title = "Kembalikan ke Parameter Kernel Stock?",
                message = "Seluruh governor CPU, frekuensi scaling, limit GPU, dan kunci watchdog darurat akan dikembalikan ke setelan aman standar pabrik (OEM).",
                confirmLabel = "Pulihkan ke Stock",
                icon = Icons.Default.Restore,
                isDestructive = true,
                accentColor = SemanticDanger,
                onConfirm = {
                    pendingConfirmToolId = null
                    onAction("reset_to_stock")
                },
                onDismiss = { pendingConfirmToolId = null }
            )
        }
    }

    val primary = MaterialTheme.colorScheme.primary
    LynxCard(
        title = "Utilitas Pemeliharaan 1-Sentuh",
        icon = Icons.Default.Handyman,
        accentColor = primary
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "Optimasi cepat dan pemulihan instan subsistem kernel tanpa perlu me-reboot perangkat.",
                color = TextSecondary,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            // Status output eksekusi terakhir
            uiState.lastMaintenanceOutput?.let { lastOut ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = primary.copy(alpha = 0.12f),
                    border = BorderStroke(0.6.dp, primary.copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Info, null, tint = primary, modifier = Modifier.size(15.dp))
                        Text(
                            text = lastOut,
                            color = TextPrimary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                }
            }

            // Grid 2 Kolom untuk 6 utilitas
            val tools = listOf(
                MaintenanceToolItem(
                    id = "drop_caches",
                    title = "Bersihkan Cache RAM",
                    desc = "Drop pagecache & inodes",
                    icon = Icons.Default.CleaningServices,
                    accent = primary
                ),
                MaintenanceToolItem(
                    id = "fstrim",
                    title = "TRIM Penyimpanan",
                    desc = "Optimasi blok UFS / eMMC",
                    icon = Icons.Default.Storage,
                    accent = primary
                ),
                MaintenanceToolItem(
                    id = "compact_memory",
                    title = "Kompaksi RAM",
                    desc = "Reduksi fragmentasi kernel",
                    icon = Icons.Default.Compress,
                    accent = primary
                ),
                MaintenanceToolItem(
                    id = "restart_audioserver",
                    title = "Restart Audioserver",
                    desc = "Atasi audio lag & glitch",
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    accent = SemanticWarn
                ),
                MaintenanceToolItem(
                    id = "flush_logs",
                    title = "Flush Buffer Log",
                    desc = "Reset dmesg & logcat",
                    icon = Icons.Default.LayersClear,
                    accent = SemanticWarn
                ),
                MaintenanceToolItem(
                    id = "reset_to_stock",
                    title = "Reset Kernel Stock",
                    desc = "Kembalikan ke standar OEM",
                    icon = Icons.Default.Restore,
                    accent = SemanticDanger
                )
            )

            for (row in tools.chunked(2)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max)
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (tool in row) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = BgSurfaceLowest,
                            border = BorderStroke(0.7.dp, tool.accent.copy(alpha = 0.32f)),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .heightIn(min = 88.dp),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                when (tool.id) {
                                    "restart_audioserver", "flush_logs", "reset_to_stock" -> {
                                        pendingConfirmToolId = tool.id
                                    }
                                    else -> onAction(tool.id)
                                }
                            }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(tool.icon, null, tint = tool.accent, modifier = Modifier.size(18.dp))
                                    if (uiState.isMaintenanceExecuting) {
                                        CircularProgressIndicator(color = tool.accent, strokeWidth = 1.5.dp, modifier = Modifier.size(12.dp))
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = tool.title,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp,
                                        lineHeight = 15.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = tool.desc,
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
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



/**
 * Swipeable Tab Pager untuk Halaman Subsystem & Deep Tunables.
 * Mengintegrasikan LynxTabPager dengan 3 tab (Sistem & GSI, Deep Sysfs, Alat Kernel)
 * dan retensi scroll state mandiri per-halaman.
 */
@Composable
fun SystemSwipeableSubscreen(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    subscreenFling: FlingBehavior,
    onNavigateToTool: (String, String?) -> Unit = { _, _ -> },
    onOpenScriptsTab: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val page0State = rememberLazyListState()
    val page1State = rememberLazyListState()
    val page2State = rememberLazyListState()
    val page3State = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.selectSystemTab(uiState.selectedSystemTab)
    }

    LynxTabPager(
        pageCount = 4,
        selectedPage = uiState.selectedSystemTab.coerceIn(0, 3),
        onPageSelected = { viewModel.selectSystemTab(it) },
        tabRow = { curPage, onSelect ->
            SystemTabRow(
                selectedTab = curPage,
                onSelectTab = onSelect,
                modifier = Modifier.fillMaxWidth()
            )
        },
        modifier = modifier
    ) { page ->
        val listState = when (page) {
            0 -> page0State
            1 -> page1State
            2 -> page2State
            else -> page3State
        }
        LynxPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = {
                if (isRefreshing) return@LynxPullToRefreshBox
                isRefreshing = true
                scope.launch {
                    try {
                        viewModel.refreshSystemFrameworkSummary(force = true)
                        viewModel.refreshDevOptsStatus()
                        delay(450L)
                    } finally {
                        isRefreshing = false
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        ) {
        LazyColumn(
            state = listState,
            flingBehavior = subscreenFling,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "system_p${page}_top") { Spacer(Modifier.height(4.dp)) }
            item(key = "subscreen_system_tab_$page") {
                SystemSubscreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    targetTab = page,
                    onNavigateToTool = onNavigateToTool,
                    onOpenScriptsTab = onOpenScriptsTab
                )
            }
            item(key = "system_p${page}_bottom") { Spacer(modifier = Modifier.height(24.dp).navigationBarsPadding()) }
        }
        }
    }
}

/**
 * Backward compatibility alias untuk legacy call sites.
 */
@Composable
fun TuningSystemCategory(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    onAddAppClick: () -> Unit = {},
    onEditRuleClick: (AppProfileRule) -> Unit = {},
    modifier: Modifier = Modifier
) {
    SystemSubscreen(
        uiState = uiState,
        viewModel = viewModel,
        targetTab = 0,
        modifier = modifier
    )
}
