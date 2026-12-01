package com.noir.lynx.ui

import androidx.activity.ComponentActivity
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.BuildConfig
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.designsystem.theme.*
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * SettingsTabContent — Tab Khusus untuk Preferensi Aplikasi & Ekosistem Lynx.
 *
 * Menampung setelan bahasa, personalisasi warna aksen, telemetri versi ekosistem,
 * dan utilitas pemulihan stok pabrik.
 * Mematuhi garansi edge-to-edge dengan navbar bottom clearance 135dp.
 */
@Composable
fun SettingsTabContent(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    currentAccent: Color,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var isRestoringStock by remember { mutableStateOf(false) }
    var restoreFeedback by remember { mutableStateOf<String?>(null) }
    var selinuxStatus by remember { mutableStateOf("Memeriksa...") }
    var socPlatform by remember { mutableStateOf("Memeriksa...") }
    var moduleVersion by remember { mutableStateOf("${BuildConfig.MODULE_VERSION_NAME} (Deity Hybrid)") }

    // Fetch SoC platform, SELinux, & live module version asynchronously
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val se = Shell.cmd("getenforce").exec().out.firstOrNull() ?: "Enforcing"
            val mtkCheck = Shell.cmd("[ -d /proc/ppm ] || [ -d /proc/ged ] && echo mtk || echo qcom").exec().out.firstOrNull() ?: "qcom"
            val liveModVer = Shell.cmd("grep '^version=' /data/adb/modules/Lynx/module.prop 2>/dev/null | head -n 1 | cut -d= -f2-").exec().out.firstOrNull()?.trim()
            selinuxStatus = se
            socPlatform = if (mtkCheck == "mtk") "MediaTek Dimensity/Helio" else "Qualcomm Snapdragon"
            if (!liveModVer.isNullOrBlank()) {
                moduleVersion = "$liveModVer (Deity Hybrid)"
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // ── 1. PINNED HEADER / TOPBAR ──────────────────────────────────────
        Surface(
            color = BgDeepOled.copy(alpha = 0.96f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Category Icon Tile
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = currentAccent.copy(alpha = 0.15f),
                        border = BorderStroke(0.8.dp, currentAccent.copy(alpha = 0.4f)),
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = null,
                                tint = currentAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // Title & Subtitle
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pengaturan & Preferensi",
                            color = TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        Text(
                            text = "Setelan Aplikasi, Ekosistem Lynx & Pemulihan",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                }
                HorizontalDivider(color = BorderGlass)
            }
        }

        // ── 2. SCROLLABLE SETTINGS BODY (135DP CLEARANCE) ───────────────────
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ── A. BAHASA APLIKASI (LANGUAGE SETTINGS) ──────────────────────
            val currentLanguage = AppLocale.selected(context)

            Text(
                text = "BAHASA ANTARMUKA (APP LOCALE)",
                color = TextSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(1.dp, BorderGlass),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val languages = listOf(
                        Triple(AppLocale.SYSTEM, "🌐 Ikuti Sistem (Default)", "Mengikuti setelan bahasa global perangkat Android Anda"),
                        Triple(AppLocale.INDONESIAN, "🇮🇩 Bahasa Indonesia", "Gunakan antarmuka lengkap dalam Bahasa Indonesia"),
                        Triple(AppLocale.ENGLISH, "🇬🇧 English", "Switch application interface to English")
                    )

                    languages.forEach { (tag, label, desc) ->
                        val isSelected = currentLanguage == tag
                        Surface(
                            onClick = {
                                if (currentLanguage != tag) {
                                    AppLocale.setSelected(context, tag)
                                    (context as? ComponentActivity)?.recreate()
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) currentAccent.copy(alpha = 0.12f) else BgElevated,
                            border = BorderStroke(
                                if (isSelected) 1.2.dp else 0.8.dp,
                                if (isSelected) currentAccent else BorderSubtle
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isSelected) currentAccent.copy(alpha = 0.2f) else Color.Transparent,
                                    border = BorderStroke(1.5.dp, if (isSelected) currentAccent else BorderSubtle),
                                    modifier = Modifier.size(20.dp)
                                ) {
                                    if (isSelected) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Surface(
                                                shape = CircleShape,
                                                color = currentAccent,
                                                modifier = Modifier.size(8.dp)
                                            ) {}
                                        }
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = label,
                                        color = if (isSelected) TextPrimary else TextPrimary.copy(alpha = 0.85f),
                                        fontSize = 12.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                    Text(
                                        text = desc,
                                        color = TextSecondary,
                                        fontSize = 10.5.sp,
                                        lineHeight = 14.sp,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── B. PERSONALISASI AKSEN WARNA (THEME & ACCENTS) ──────────────
            Text(
                text = "WARNA AKSEN ANTARMUKA (ACCENT COLOR)",
                color = TextSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(1.dp, BorderGlass),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Pilih aksen warna untuk kartu aktif, slider, dan tombol:",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )

                    val accents = listOf(
                        Triple("cyan", AccentCyan, "Cyan Cyber"),
                        Triple("blue", AccentBlue, "Sapphire Blue"),
                        Triple("purple", AccentPurple, "Amethyst"),
                        Triple("orange", AccentOrange, "Amber Flame"),
                        Triple("red", AccentRed, "Crimson"),
                        Triple("green", AccentGreen, "Emerald Green")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        accents.forEach { (key, color, _) ->
                            val isSelected = uiState.selectedAccent == key || (uiState.selectedAccent.isEmpty() && key == "cyan")
                            Surface(
                                onClick = { viewModel.setAccentColor(key) },
                                shape = CircleShape,
                                color = color.copy(alpha = if (isSelected) 0.35f else 0.15f),
                                border = BorderStroke(
                                    if (isSelected) 2.dp else 1.dp,
                                    if (isSelected) color else color.copy(alpha = 0.4f)
                                ),
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Surface(
                                        shape = CircleShape,
                                        color = color,
                                        modifier = Modifier.size(if (isSelected) 18.dp else 14.dp)
                                    ) {
                                        if (isSelected) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = Color.Black,
                                                    modifier = Modifier.size(12.dp)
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

            // ── C. INFORMASI EKOSISTEM LYNX (SYSTEM & BUILD INFO) ───────────
            Text(
                text = "INFORMASI EKOSISTEM LYNX",
                color = TextSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(1.dp, BorderGlass),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    InfoRow(label = "Versi Mesin Kernel", value = moduleVersion)
                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.5f))
                    InfoRow(label = "Versi Lynx Companion", value = "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.5f))
                    InfoRow(label = "Pustaka Akses Root", value = "libsu (KernelSU / APatch / Magisk)", valueColor = AccentGreen)
                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.5f))
                    InfoRow(label = "Arsitektur Chipset", value = socPlatform, valueColor = AccentCyan)
                    HorizontalDivider(color = BorderGlass.copy(alpha = 0.5f))
                    InfoRow(label = "Status SELinux", value = selinuxStatus, valueColor = if (selinuxStatus.equals("Enforcing", ignoreCase = true)) AccentGreen else AccentOrange)
                }
            }

            // ── D. PEMULIHAN MEDIA STOK (RESTORE STOCK FACTORY) ─────────────
            Text(
                text = "PEMULIHAN MEDIA STOK & DEFAULT",
                color = TextSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = BgSurfaceLowest,
                border = BorderStroke(1.dp, BorderGlass),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Kembalikan seluruh properti multimedia, ranking codec, dan swapinterval ke konfigurasi bawaan stok pabrik jika mengalami kendala.",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )

                    if (restoreFeedback != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = AccentGreen.copy(alpha = 0.15f),
                            border = BorderStroke(0.8.dp, AccentGreen),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = restoreFeedback!!,
                                color = AccentGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (!isRestoringStock) {
                                isRestoringStock = true
                                coroutineScope.launch {
                                    withContext(Dispatchers.IO) {
                                        Shell.cmd(
                                            "resetprop -p --delete debug.stagefright.ccodec 2>/dev/null",
                                            "resetprop -p --delete debug.egl.swapinterval 2>/dev/null",
                                            "resetprop -p --delete media.stagefright.omx-codec 2>/dev/null",
                                            "killall -9 mediaserver media.swcodec 2>/dev/null"
                                        ).exec()
                                        Thread.sleep(700)
                                    }
                                    restoreFeedback = "Setelan media berhasil dikembalikan ke bawaan stok!"
                                    isRestoringStock = false
                                }
                            }
                        },
                        enabled = !isRestoringStock,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                        border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        if (isRestoringStock) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AccentRed)
                            Spacer(Modifier.width(8.dp))
                            Text("Mengembalikan...", color = AccentRed, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        } else {
                            Icon(imageVector = Icons.Default.Restore, contentDescription = null, tint = AccentRed, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Kembalikan Setelan Media ke Stok Pabrik", color = AccentRed, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // ── 3. BOTTOM CLEARANCE SPACER (135DP FOR DOCK) ─────────────────
            Spacer(modifier = Modifier.height(135.dp).navigationBarsPadding())
        }
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
    valueColor: Color = TextPrimary
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = TextSecondary,
            fontSize = 11.sp
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}
