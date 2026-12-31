package com.noir.lynx.feature.hwtests.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.deviceinfo.ui.CompassLevelTestSheet
import com.noir.lynx.feature.deviceinfo.ui.DeadPixelTestDialog
import com.noir.lynx.feature.deviceinfo.ui.GnssSatelliteTestSheet
import com.noir.lynx.feature.deviceinfo.ui.HapticAudioTestSheet
import com.noir.lynx.feature.deviceinfo.ui.HardwareTestType
import com.noir.lynx.feature.deviceinfo.ui.MicEarpieceKeysTestSheet
import com.noir.lynx.feature.deviceinfo.ui.MultiTouchTestDialog
import com.noir.lynx.feature.deviceinfo.ui.StorageSpeedTestSheet
import com.noir.lynx.feature.deviceinfo.ui.TouchSamplingRateDialog
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider

/**
 * HardwareTestsSubscreen — Centralized single hub inside Halaman Alat for all
 * 8 interactive hardware diagnostics formerly scattered across Device Info tabs.
 */
@Composable
fun HardwareTestsSubscreen(
    iconStyle: String,
    initialTest: HardwareTestType? = null,
    initialTestRequestKey: Int = 0,
    onInitialTestConsumed: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val en = AppLocale.isEnglish(context)
    fun L(id: String, eng: String) = if (en) eng else id
    val isTonal = iconStyle.equals("tonal", ignoreCase = true)
    val dividerPad = if (isTonal) 66.dp else 54.dp
    val screenBg = if (isDark) cs.background else cs.surfaceContainerHigh
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var activeTest by remember { mutableStateOf<HardwareTestType?>(null) }

    LaunchedEffect(initialTest, initialTestRequestKey) {
        if (initialTest != null) {
            activeTest = initialTest
            onInitialTestConsumed()
        }
    }

    val listState = rememberLazyListState()
    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 4 }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBg)
            .statusBarsPadding()
    ) {
        LynxSubscreenTopBar(
            title = L("Uji perangkat keras", "Hardware tests"),
            subtitle = L("Layar, sentuh, audio, sensor & penyimpanan", "Display, touch, audio, sensors & storage"),
            onBack = onBack,
            backContentDescription = L("Kembali", "Back"),
            categoryIcon = Icons.Rounded.GraphicEq,
            categoryAccent = cs.primary,
            containerColor = screenBg,
            showDivider = isScrolled
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp + navBottom)
        ) {
            item(key = "grp_display_touch") {
                SettingsGroupLabel(
                    text = L("Layar & sentuh", "Display & touch"),
                    modifier = Modifier.padding(top = 6.dp)
                )
                SettingsGroupCard {
                    HwTestRow(
                        title = L("Piksel mati & warna", "Dead pixel & color"),
                        subtitle = L("Uji merah, hijau, biru, putih, hitam & gradasi", "Test RGB, white, black OLED & gradient"),
                        icon = Icons.Rounded.Palette,
                        isTonal = isTonal,
                        onClick = { activeTest = HardwareTestType.DEAD_PIXEL }
                    )
                    SettingsInsetDivider(startPadding = dividerPad)
                    HwTestRow(
                        title = L("Multi-sentuh", "Multi-touch"),
                        subtitle = L("Deteksi posisi & jumlah jari bersamaan", "Detect simultaneous fingers & coordinates"),
                        icon = Icons.Rounded.TouchApp,
                        isTonal = isTonal,
                        onClick = { activeTest = HardwareTestType.MULTI_TOUCH }
                    )
                    SettingsInsetDivider(startPadding = dividerPad)
                    HwTestRow(
                        title = L("Laju sentuh (Hz)", "Touch sampling rate (Hz)"),
                        subtitle = L("Ukur respons sentuhan real-time & puncak", "Measure live & peak touch report rate"),
                        icon = Icons.Rounded.Speed,
                        isTonal = isTonal,
                        onClick = { activeTest = HardwareTestType.TOUCH_RATE_HZ }
                    )
                }
            }

            item(key = "grp_audio_keys") {
                SettingsGroupLabel(L("Audio, getar & tombol", "Audio, haptic & keys"))
                SettingsGroupCard {
                    HwTestRow(
                        title = L("Speaker & getar", "Speaker & haptic"),
                        subtitle = L("Nada stereo kiri/kanan & pola getaran", "Stereo L/R tone & vibration patterns"),
                        icon = Icons.Rounded.Vibration,
                        isTonal = isTonal,
                        onClick = { activeTest = HardwareTestType.HAPTIC_SPEAKER }
                    )
                    SettingsInsetDivider(startPadding = dividerPad)
                    HwTestRow(
                        title = L("Mikrofon, earpiece & tombol", "Mic, earpiece & keys"),
                        subtitle = L("Uji dBFS mikrofon, speaker atas & tombol volume", "Test mic dBFS, earpiece tone & volume keys"),
                        icon = Icons.Rounded.Mic,
                        isTonal = isTonal,
                        onClick = { activeTest = HardwareTestType.MIC_EARPIECE_KEYS }
                    )
                }
            }

            item(key = "grp_sensors_gnss") {
                SettingsGroupLabel(L("Sensor & lokasi", "Sensors & location"))
                SettingsGroupCard {
                    HwTestRow(
                        title = L("Kompas & waterpass", "Compass & bubble level"),
                        subtitle = L("Arah mata angin & kalibrasi kemiringan nol", "Cardinal heading & zero-tilt calibration"),
                        icon = Icons.Rounded.Explore,
                        isTonal = isTonal,
                        onClick = { activeTest = HardwareTestType.COMPASS_LEVEL }
                    )
                    SettingsInsetDivider(startPadding = dividerPad)
                    HwTestRow(
                        title = L("Satelit GNSS", "GNSS satellites"),
                        subtitle = L("Jumlah satelit terlihat, terkunci & sinyal C/N0", "Satellites in view, fix count & C/N0 signal"),
                        icon = Icons.Rounded.GpsFixed,
                        isTonal = isTonal,
                        onClick = { activeTest = HardwareTestType.GNSS_SATELLITES }
                    )
                }
            }

            item(key = "grp_storage") {
                SettingsGroupLabel(L("Penyimpanan", "Storage"))
                SettingsGroupCard {
                    HwTestRow(
                        title = L("Kecepatan baca & tulis", "Read & write speed"),
                        subtitle = L("Uji berurutan 32 MB pada ruang cache internal", "32 MB sequential benchmark in app cache"),
                        icon = Icons.Rounded.Storage,
                        isTonal = isTonal,
                        onClick = { activeTest = HardwareTestType.STORAGE_BENCH }
                    )
                }
            }

            item(key = "hw_tests_note") {
                Text(
                    text = L(
                        "Seluruh pengujian berjalan aman di perangkat tanpa mengubah partisi atau setelan sistem.",
                        "All tests run safely on-device without modifying partitions or system settings."
                    ),
                    color = cs.onSurfaceVariant,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 14.dp)
                )
            }
        }
    }

    when (activeTest) {
        HardwareTestType.DEAD_PIXEL -> DeadPixelTestDialog(onDismiss = { activeTest = null })
        HardwareTestType.MULTI_TOUCH -> MultiTouchTestDialog(onDismiss = { activeTest = null })
        HardwareTestType.TOUCH_RATE_HZ -> TouchSamplingRateDialog(onDismiss = { activeTest = null })
        HardwareTestType.HAPTIC_SPEAKER -> HapticAudioTestSheet(onDismiss = { activeTest = null })
        HardwareTestType.MIC_EARPIECE_KEYS -> MicEarpieceKeysTestSheet(onDismiss = { activeTest = null })
        HardwareTestType.COMPASS_LEVEL -> CompassLevelTestSheet(onDismiss = { activeTest = null })
        HardwareTestType.STORAGE_BENCH -> StorageSpeedTestSheet(onDismiss = { activeTest = null })
        HardwareTestType.GNSS_SATELLITES -> GnssSatelliteTestSheet(onDismiss = { activeTest = null })
        null -> Unit
    }
}

@Composable
private fun HwTestRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isTonal: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isTonal) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(cs.primary.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = cs.primary, modifier = Modifier.size(19.dp))
            }
        } else {
            Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(21.dp))
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = cs.onSurface,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = subtitle,
                color = cs.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
            modifier = Modifier.size(18.dp)
        )
    }
}
