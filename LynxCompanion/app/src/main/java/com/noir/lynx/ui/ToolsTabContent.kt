package com.noir.lynx.ui

import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.designsystem.tweak.*
import com.noir.lynx.designsystem.profile.*
import com.noir.lynx.feature.battery.*
import com.noir.lynx.feature.battery.ui.*
import com.noir.lynx.feature.battery.ui.lab.BatteryLabSubscreen
import com.noir.lynx.feature.benchmark.ui.BenchmarkLabSubscreen
import com.noir.lynx.feature.flasher.ui.FlasherSubscreen

import android.os.Bundle
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.util.VelocityTrackerAddPointsFix
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizedUiText
import androidx.compose.runtime.*
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.R
import androidx.core.view.WindowCompat
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.Bitmap
import android.graphics.Canvas
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.data.DeepTunable
import com.noir.lynx.data.TunableType
import com.noir.lynx.data.TunableOption
import com.noir.lynx.data.AppProfileRule
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import com.noir.lynx.feature.cpu.ui.*
import com.noir.lynx.feature.gpu.ui.*
import com.noir.lynx.feature.thermal.ui.*
import com.noir.lynx.feature.telemetry.ui.*
import com.noir.lynx.feature.battery.ui.*
import com.noir.lynx.feature.memory.ui.*
import com.noir.lynx.feature.network.ui.*
import com.noir.lynx.feature.system.ui.*
import com.noir.lynx.feature.navigation.model.ToolsCategory

/**
 * ToolsTabContent — Categorized Tools & Lab Hub.
 *
 * Implements a Hub View & Subscreen View pattern with luxury animations,
 * sticky pinned headers, and strict separation between diagnostic tools/benches
 * and kernel tuning parameters (Zero Redundancy).
 */
@Composable
fun ToolsTabContent(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    selectedCategory: String?,
    onSelectedCategoryChange: (String?) -> Unit,
    toolsHubLazyState: androidx.compose.foundation.lazy.LazyListState,
    toolsHubFling: FlingBehavior,
    toolsSubscreenLazyState: androidx.compose.foundation.lazy.LazyListState,
    toolsSubscreenFling: FlingBehavior,
    onNavigateToTuning: (String) -> Unit = {}
) {
    val state = uiState.state
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.loadCustomRules()
        viewModel.refreshThermalZones()
        viewModel.refreshWakelocks()
        if (uiState.capabilityReport == null) {
            viewModel.scanKernelCapabilities()
        }
    }

    var customScriptText by remember { mutableStateOf("") }
    var hasUserEditedCustomScript by remember { mutableStateOf(false) }
    var lastCustomScriptInteraction by remember { mutableLongStateOf(0L) }
    var lastCustomScriptBtnClick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(uiState.customRulesScript) {
        val now = System.currentTimeMillis()
        if (!hasUserEditedCustomScript || (now - lastCustomScriptInteraction > 3000L && customScriptText.isEmpty())) {
            customScriptText = uiState.customRulesScript
        }
    }

    AnimatedContent(
        targetState = selectedCategory,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally(animationSpec = tween(220)) { it / 3 } + fadeIn(animationSpec = tween(200)))
                    .togetherWith(slideOutHorizontally(animationSpec = tween(200)) { -it / 3 } + fadeOut(animationSpec = tween(150)))
            } else {
                (slideInHorizontally(animationSpec = tween(220)) { -it / 3 } + fadeIn(animationSpec = tween(200)))
                    .togetherWith(slideOutHorizontally(animationSpec = tween(200)) { it / 3 } + fadeOut(animationSpec = tween(150)))
            }
        },
        label = "ToolsHubTransition"
    ) { currentCategory ->
        if (currentCategory == null) {
            // ── HUB VIEW (CATEGORIZED TOOLS & LAB CARDS) ───────────────────
            LazyColumn(
                state = toolsHubLazyState,
                flingBehavior = toolsHubFling,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                item(key = "hub_header") {
                    Spacer(Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text(
                            "Pusat Alat & Lab",
                            color = TextPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "Pilih modul utilitas untuk pengujian lab, benchmark, flasher & audit kernel",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }

                item(key = "hub_tool_cards") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val details = uiState.batteryDetails
                        val health = uiState.batteryHealthStats

                        // 1. Lab Baterai & Daya (Charging & Capacity Lab)
                        val chargeBadge = if (details?.isCharging == true) {
                            "${details.currentMa} mA"
                        } else {
                            "${details?.level ?: 0}%"
                        }
                        ToolCategoryCard(
                            category = ToolsCategory.BATTERY_LAB,
                            badgeText = chargeBadge,
                            detailText1 = "Bench Pengisian Sesi",
                            detailText2 = "${health.actualCapacityMah} mAh Fisik (${health.healthPct}%)",
                            onClick = { onSelectedCategoryChange(ToolsCategory.BATTERY_LAB.id) }
                        )

                        // 2. Lab Benchmark & Optimasi
                        ToolCategoryCard(
                            category = ToolsCategory.BENCHMARK,
                            badgeText = "BENCH",
                            detailText1 = "Hardware FPS Studio",
                            detailText2 = "Storage I/O & CCleaner",
                            onClick = { onSelectedCategoryChange(ToolsCategory.BENCHMARK.id) }
                        )

                        // 3. Flasher & Partisi Boot
                        ToolCategoryCard(
                            category = ToolsCategory.FLASHER,
                            badgeText = "${uiState.backups.size} BACKUP",
                            detailText1 = "AnyKernel3 Flasher",
                            detailText2 = "Boot Backup & Restore",
                            onClick = { onSelectedCategoryChange(ToolsCategory.FLASHER.id) }
                        )

                        // 4. Pusat Log & Forensik Sistem
                        val panicBadge = if (uiState.diagnosticHubState.kernelPanic.isAbnormalReboot) "PANIC" else "LOGS"
                        ToolCategoryCard(
                            category = ToolsCategory.LOG_CENTER,
                            badgeText = panicBadge,
                            detailText1 = "Kernel Panic & Last Kmsg",
                            detailText2 = "Dropbox ANR & Log Daemon",
                            onClick = { onSelectedCategoryChange(ToolsCategory.LOG_CENTER.id) }
                        )

                        // 5. Akselerasi Video & Codec
                        ToolCategoryCard(
                            category = ToolsCategory.MEDIA_CODEC,
                            badgeText = "CODEC",
                            detailText1 = "Hardware VPU Engine",
                            detailText2 = "Switch OMX vs Codec2",
                            onClick = { onSelectedCategoryChange(ToolsCategory.MEDIA_CODEC.id) }
                        )
                    }
                }

                item(key = "hub_bottom_spacer") {
                    Spacer(modifier = Modifier.height(115.dp).navigationBarsPadding())
                }
            }
        } else if (currentCategory == ToolsCategory.LOG_CENTER.id) {
            com.noir.lynx.feature.system.ui.LogDiagnosticsSubscreen(
                uiState = uiState,
                viewModel = viewModel,
                onBack = { onSelectedCategoryChange(null) }
            )
        } else if (currentCategory == ToolsCategory.MEDIA_CODEC.id || currentCategory == "preferences") {
            com.noir.lynx.feature.media.ui.MediaCodecSubscreen(
                onBack = { onSelectedCategoryChange(null) }
            )
        } else {
            // ── SUB-PAGE VIEW WITH PERMANENT STICKY PINNED HEADER ─────────
            val cat = ToolsCategory.fromId(currentCategory) ?: ToolsCategory.BATTERY_LAB

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // 1. Sticky Header
                Surface(
                    color = Color(0xF20B0C10),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Circular Back Arrow
                            Surface(
                                onClick = { onSelectedCategoryChange(null) },
                                shape = CircleShape,
                                color = BgElevated,
                                border = BorderStroke(0.8.dp, BorderSubtle),
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowBack,
                                        contentDescription = localizedUiText("Kembali ke Pusat Alat"),
                                        tint = TextPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            // Category Icon Tile
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = BgElevated,
                                border = BorderStroke(0.8.dp, BorderSubtle),
                                modifier = Modifier.size(38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = cat.icon,
                                        contentDescription = localizedUiText(cat.title),
                                        tint = cat.accentColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            // Category Title & Subtitle
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cat.title,
                                    color = TextPrimary,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                Text(
                                    text = cat.subtitle,
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        }
                        HorizontalDivider(color = BorderGlass)
                    }
                }

                // 2. Subscreen Scrollable Content
                LazyColumn(
                    state = toolsSubscreenLazyState,
                    flingBehavior = toolsSubscreenFling,
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(key = "sub_top_spacer") {
                        Spacer(Modifier.height(8.dp))
                    }

                    when (cat) {
                        ToolsCategory.BATTERY_LAB -> {
                            item(key = "battery_lab_subscreen") {
                                BatteryLabSubscreen(
                                    uiState = uiState,
                                    viewModel = viewModel,
                                    onNavigateToTuningBattery = { onNavigateToTuning("charging") }
                                )
                            }
                        }

                        ToolsCategory.BENCHMARK -> {
                            item(key = "benchmark_lab_subscreen") {
                                BenchmarkLabSubscreen(
                                    uiState = uiState,
                                    viewModel = viewModel,
                                    onOpenOverlay = {
                                        try {
                                            val intent = android.content.Intent(context, com.noir.lynx.service.LynxFloatingHudService::class.java).apply {
                                                putExtra(com.noir.lynx.service.LynxFloatingHudService.EXTRA_STYLE, 1)
                                            }
                                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                                context.startForegroundService(intent)
                                            } else {
                                                context.startService(intent)
                                            }
                                        } catch (_: Exception) {}
                                    }
                                )
                            }
                        }

                        ToolsCategory.FLASHER -> {
                            item(key = "flasher_subscreen") {
                                FlasherSubscreen(
                                    uiState = uiState,
                                    viewModel = viewModel
                                )
                            }
                        }

                        ToolsCategory.MEDIA_CODEC -> {
                            // Handled at parent level in MediaCodecSubscreen
                        }

                        ToolsCategory.LOG_CENTER -> {
                            // Handled at parent level in LogDiagnosticsSubscreen
                        }
                    }

                    item(key = "sub_bottom_spacer") {
                        Spacer(modifier = Modifier.height(115.dp).navigationBarsPadding())
                    }
                }
            }
        }
    }
}

