package com.noir.lynx.ui

import com.noir.lynx.core.locale.localizedUiText
import androidx.compose.foundation.lazy.LazyListScope

import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.designsystem.card.*
import com.noir.lynx.designsystem.controls.*
import com.noir.lynx.designsystem.tweak.*
import com.noir.lynx.designsystem.profile.*
import com.noir.lynx.feature.battery.*
import com.noir.lynx.feature.battery.ui.*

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
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import com.noir.lynx.R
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.graphics.vector.ImageVector
import com.noir.lynx.feature.cpu.ui.*
import com.noir.lynx.feature.gpu.ui.*
import com.noir.lynx.feature.thermal.ui.*
import com.noir.lynx.feature.telemetry.ui.*
import com.noir.lynx.feature.battery.ui.*
import com.noir.lynx.feature.memory.ui.*
import com.noir.lynx.feature.network.ui.*
import com.noir.lynx.feature.system.ui.*
import com.noir.lynx.feature.navigation.model.TuningCategory

internal fun LazyListScope.dashboardHeaderItem(
    uiState: LynxUiState,
    viewModel: LynxViewModel,
    currentAccent: Color,
    onExtremeConfirmRequired: () -> Unit = {},
    onNavigateToProfilesCatalog: () -> Unit = {},
    onNavigateToAutomationRules: () -> Unit = {}
) {
    val activeProfile = uiState.state.activeProfile
    val hasProfileOverrides = uiState.state.profileOverrides.isNotEmpty()
    val selectedAccent = uiState.selectedAccent
    val customSeedHex = uiState.customSeedHex
    val activeModeToast = uiState.activeModeToast
    val modeFeedbackDualMorph = uiState.modeFeedbackDualMorph
    val modeFeedbackStyle = uiState.modeFeedbackStyle
    val isAppAutomationActive = uiState.isAppAutomationActive
    val automationActiveGameName = uiState.automationActiveGameName
    val automationBaselineProfile = uiState.automationBaselineProfile
    val enabledRulesCount = uiState.appProfileRules.count { it.enabled }
    val socPlatformName = uiState.socPlatformName
    val kernelProfileCatalog = uiState.kernelProfileCatalog

    item(key = "header") {
        DashboardHeaderCard(
            activeProfile = activeProfile,
            hasProfileOverrides = hasProfileOverrides,
            selectedAccent = selectedAccent,
            customSeedHex = customSeedHex,
            activeModeToast = activeModeToast,
            modeFeedbackDualMorph = modeFeedbackDualMorph,
            modeFeedbackStyle = modeFeedbackStyle,
            isAppAutomationActive = isAppAutomationActive,
            automationActiveGameName = automationActiveGameName,
            automationBaselineProfile = automationBaselineProfile,
            enabledRulesCount = enabledRulesCount,
            socPlatformName = socPlatformName,
            kernelProfileCatalog = kernelProfileCatalog,
            viewModel = viewModel,
            currentAccent = currentAccent,
            onExtremeConfirmRequired = onExtremeConfirmRequired,
            onNavigateToProfilesCatalog = onNavigateToProfilesCatalog,
            onNavigateToAutomationRules = onNavigateToAutomationRules
        )
    }
}

@Composable
private fun DashboardHeaderCard(
    activeProfile: String,
    hasProfileOverrides: Boolean,
    selectedAccent: String,
    customSeedHex: String,
    activeModeToast: com.noir.lynx.data.ModeToastData?,
    modeFeedbackDualMorph: Boolean,
    modeFeedbackStyle: String,
    isAppAutomationActive: Boolean,
    automationActiveGameName: String?,
    automationBaselineProfile: String,
    enabledRulesCount: Int,
    socPlatformName: String,
    kernelProfileCatalog: com.noir.lynx.profiles.KernelProfileCatalog,
    viewModel: LynxViewModel,
    currentAccent: Color,
    onExtremeConfirmRequired: () -> Unit,
    onNavigateToProfilesCatalog: () -> Unit,
    onNavigateToAutomationRules: () -> Unit
) {
    val context = LocalContext.current
    val isDark = LocalLynxThemeDark.current
    val activePalette = LocalLynxPalette.current
    var showThemePalette by remember { mutableStateOf(false) }
    var showCustomSeedDialog by remember { mutableStateOf(false) }
    BackHandler(enabled = showThemePalette) { showThemePalette = false }

    if (showCustomSeedDialog) {
        CustomSeedColorDialog(
            initialHex = customSeedHex,
            onApplySeed = { hex ->
                viewModel.setCustomSeedHex(hex)
                showCustomSeedDialog = false
            },
            onDismiss = { showCustomSeedDialog = false }
        )
    }

        // ── Clean Compact Unified All-in-One Header Card ────────────
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, BorderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                // ── ROW 1: Brand logo, Deity/SoC dynamic status, and balanced right-side actions. ──
                val isDormant = activeProfile.equals("dormant", ignoreCase = true)
                val compactSoc = remember(socPlatformName) { formatHeaderSocLabel(socPlatformName) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.8.dp, BorderSubtle),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_lynx_logo),
                                contentDescription = localizedUiText("Lynx App Icon"),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = "Lynx Kernel",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                letterSpacing = 0.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val activeToast = activeModeToast
                            val showMorph = activeToast != null &&
                                modeFeedbackStyle != com.noir.lynx.data.ModeFeedbackCatalog.STYLE_DISABLED &&
                                (modeFeedbackDualMorph || modeFeedbackStyle == "header_morph")
                            AnimatedContent(
                                targetState = if (showMorph) activeToast else null,
                                transitionSpec = {
                                    (slideInVertically { -it } + fadeIn(tween(140)))
                                        .togetherWith(slideOutVertically { it } + fadeOut(tween(140)))
                                },
                                label = "HeaderSubtitleMorph"
                            ) { toast ->
                                if (toast != null) {
                                    val morphColor = resolveToastAccent(toast)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            shape = CircleShape,
                                            color = morphColor,
                                            modifier = Modifier.size(6.dp)
                                        ) {}
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = com.noir.lynx.data.ModeFeedbackCatalog.formatHeaderMorphText(toast),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = morphColor,
                                            letterSpacing = 0.2.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                } else {
                                    val dotColor = if (isDormant) SemanticWarn else AccentGreen
                                    val subLabel = when {
                                        isDormant -> "Deity • Siaga Awal"
                                        compactSoc.isNotBlank() -> "Deity • $compactSoc"
                                        else -> "Codename: Deity"
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            shape = CircleShape,
                                            color = dotColor,
                                            modifier = Modifier.size(6.dp)
                                        ) {}
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = subLabel,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = dotColor,
                                            letterSpacing = 0.15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Right-side actions: accessible >= 44dp targets, capsule Kustom › matching dashboard cards
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = { viewModel.setThemeMode(if (isDark) "light" else "dark") },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(0.8.dp, BorderSubtle),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                                        contentDescription = localizedUiText("Ubah Mode Terang / Gelap"),
                                        tint = currentAccent,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = { showThemePalette = !showThemePalette },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (showThemePalette) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(0.8.dp, if (showThemePalette) currentAccent else BorderSubtle),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Palette,
                                        contentDescription = localizedUiText("Pilih Tema Antarmuka"),
                                        tint = if (showThemePalette) MaterialTheme.colorScheme.onPrimaryContainer else currentAccent,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }

                        Surface(
                            onClick = onNavigateToProfilesCatalog,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            border = BorderStroke(0.8.dp, currentAccent.copy(alpha = 0.36f)),
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 11.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Kustom",
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "liga 0, dlig 0, calt 0")
                                )
                                Spacer(Modifier.width(1.dp))
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = localizedUiText("Buka Profil Kustom"),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }

                // ── EXPANDABLE PALETTE: 8 Palet MD3 + Custom Seed (Light/Dark Reference) ──
                AnimatedVisibility(
                    visible = showThemePalette,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    val normKey = normalizePaletteKey(selectedAccent)
                    Column {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.8.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = "TEMA WARNA MD3",
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 0.4.sp
                                        )
                                        Text(
                                            text = activePalette.name,
                                            color = currentAccent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Surface(
                                        onClick = { showCustomSeedDialog = true },
                                        shape = CircleShape,
                                        color = if (normKey == "custom") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(0.8.dp, if (normKey == "custom") currentAccent else BorderSubtle),
                                        modifier = Modifier.heightIn(min = 36.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(parseHexColorOrNull(customSeedHex) ?: currentAccent)
                                            )
                                            Text(
                                                text = "Custom Seed",
                                                color = if (normKey == "custom") MaterialTheme.colorScheme.onPrimaryContainer else TextPrimary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    LynxMd3Palettes.chunked(4).forEach { rowPalettes ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            rowPalettes.forEach { pal ->
                                                val isSelected = normKey == pal.id
                                                val scheme = if (isDark) pal.dark else pal.light
                                                Surface(
                                                    onClick = { viewModel.setAccentColor(pal.id) },
                                                    shape = RoundedCornerShape(11.dp),
                                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                                    border = BorderStroke(
                                                        if (isSelected) 1.5.dp else 0.8.dp,
                                                        if (isSelected) MaterialTheme.colorScheme.primary else BorderSubtle
                                                    ),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(44.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .padding(horizontal = 7.dp, vertical = 10.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .height(16.dp)
                                                                .clip(RoundedCornerShape(5.dp))
                                                                .border(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f), RoundedCornerShape(5.dp)),
                                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                        ) {
                                                            Box(Modifier.weight(1.8f).fillMaxHeight().background(scheme.primary))
                                                            Box(Modifier.weight(1f).fillMaxHeight().background(scheme.primaryContainer))
                                                            Box(Modifier.weight(1f).fillMaxHeight().background(scheme.secondary))
                                                            Box(Modifier.weight(1f).fillMaxHeight().background(scheme.tertiary))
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
                }

                Spacer(modifier = Modifier.height(10.dp))

                // ── SMART AUTOMATION & BASELINE STATUS CAPSULE BANNER ──
                val isAutoRunning = isAppAutomationActive || com.noir.lynx.service.LynxAppAutomationService.isRunning
                val isAutoProfile = activeProfile.equals("auto", ignoreCase = true)
                val activeGamePkg = com.noir.lynx.service.LynxAppAutomationService.activeGamePackage
                val activeGameName = automationActiveGameName ?: com.noir.lynx.service.LynxAppAutomationService.activeGameName
                val hasOverrides = hasProfileOverrides || (activeGamePkg != null)
                val baselineId = automationBaselineProfile.ifBlank {
                    com.noir.lynx.service.LynxAppAutomationService.currentBaseline
                }
                val resolvedBaselineId = when (baselineId.lowercase().trim()) {
                    "powersave" -> "powersave"
                    "performance" -> "performance"
                    "extreme" -> "extreme"
                    else -> "balance"
                }
                val baselineDisplayName = when (resolvedBaselineId) {
                    "performance" -> "Performa"
                    "extreme" -> "Ekstrem"
                    "powersave" -> "Hemat"
                    else -> "Seimbang"
                }
                val activeProfileDisplayName = when (activeProfile.lowercase().trim()) {
                    "performance" -> "Performa"
                    "extreme" -> "Ekstrem"
                    "powersave" -> "Hemat"
                    else -> "Seimbang"
                }

                if (isDormant || isAutoProfile || hasOverrides || isAutoRunning) {
                    val semantic = LocalLynxSemanticColors.current
                    val pillAccent = when {
                        isDormant -> TextSecondary
                        hasOverrides -> SemanticWarn
                        isAutoProfile -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.tertiary
                    }
                    val pillSurface = when {
                        isDormant -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                        hasOverrides -> semantic.warnContainer.copy(alpha = 0.42f)
                        isAutoProfile -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.46f)
                        else -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.42f)
                    }
                    val pillBorderColor = if (isDormant) BorderSubtle else pillAccent.copy(alpha = 0.35f)
                    val pillBadgeBg = when {
                        isDormant -> MaterialTheme.colorScheme.surfaceContainer
                        hasOverrides -> semantic.warnContainer
                        isAutoProfile -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.tertiaryContainer
                    }
                    val pillBadgeTint = when {
                        isDormant -> TextSecondary
                        hasOverrides -> semantic.onWarnContainer
                        isAutoProfile -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onTertiaryContainer
                    }
                    val pillIcon = when {
                        isDormant -> Icons.Default.Shield
                        hasOverrides -> Icons.Default.SportsEsports
                        isAutoProfile -> Icons.Default.AutoMode
                        else -> Icons.Default.Tune
                    }
                    val pillTitle = when {
                        isDormant -> "Siaga Awal (Standby)"
                        activeGameName != null -> "Mengunci: $activeGameName"
                        hasOverrides -> "Override Otomasi Aktif"
                        isAutoProfile -> "Engine Auto (AI) Aktif"
                        else -> "Otomasi Per-App Siaga"
                    }
                    val pillSubtext = when {
                        isDormant -> "Pilih profil di bawah untuk mulai"
                        hasOverrides -> "Mode $activeProfileDisplayName • Pulih ke $baselineDisplayName"
                        isAutoProfile -> "Adaptif pintar • Pulih ke $baselineDisplayName"
                        enabledRulesCount > 0 -> "$enabledRulesCount aturan • Pulih ke $baselineDisplayName"
                        else -> "Memantau • Pulih ke $baselineDisplayName"
                    }

                    Surface(
                        onClick = if (isDormant) onNavigateToProfilesCatalog else onNavigateToAutomationRules,
                        shape = RoundedCornerShape(12.dp),
                        color = pillSurface,
                        border = BorderStroke(0.8.dp, pillBorderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = pillBadgeBg,
                                    border = BorderStroke(0.6.dp, pillBorderColor),
                                    modifier = Modifier.size(26.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = pillIcon,
                                            contentDescription = null,
                                            tint = pillBadgeTint,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = pillTitle,
                                        color = if (isDormant) TextPrimary else pillAccent,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.1.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "liga 0, dlig 0, calt 0")
                                    )
                                    Text(
                                        text = pillSubtext,
                                        color = TextSecondary,
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "liga 0, dlig 0, calt 0")
                                    )
                                }
                            }

                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                border = BorderStroke(0.6.dp, pillBorderColor)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 3.dp, bottom = 3.dp)
                                ) {
                                    Text(
                                        text = if (isDormant) "Profil" else "Atur",
                                        color = if (isDormant) TextPrimary else pillAccent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ChevronRight,
                                        contentDescription = null,
                                        tint = if (isDormant) TextPrimary else pillAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // ── BARIS 2: 4-Way Segmented Kernel Performance Profiles (MD3 Role Triad) ──
                val standardProfiles = listOf(
                    HeaderModeItem(
                        id = "powersave",
                        label = "Hemat",
                        subtitle = if (isAutoProfile && resolvedBaselineId == "powersave") "Auto (AI)" else "Efisien",
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        onContainerColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        icon = Icons.Default.BatteryChargingFull
                    ),
                    HeaderModeItem(
                        id = "balance",
                        label = "Seimbang",
                        subtitle = if (isAutoProfile && resolvedBaselineId == "balance") "Auto (AI)" else "Harian",
                        accentColor = MaterialTheme.colorScheme.primary,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        onContainerColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        icon = Icons.Default.Tune
                    ),
                    HeaderModeItem(
                        id = "performance",
                        label = "Performa",
                        subtitle = if (isAutoProfile && resolvedBaselineId == "performance") "Auto (AI)" else "Gaming",
                        accentColor = MaterialTheme.colorScheme.secondary,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        onContainerColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        icon = Icons.Default.Speed
                    ),
                    HeaderModeItem(
                        id = "extreme",
                        label = "Ekstrem",
                        subtitle = if (isAutoProfile && resolvedBaselineId == "extreme") "Auto (AI)" else "Maksimal",
                        accentColor = SemanticDanger,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        onContainerColor = MaterialTheme.colorScheme.onErrorContainer,
                        icon = Icons.Default.LocalFireDepartment
                    ),
                )

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val useTwoByTwo = maxWidth < 340.dp
                    val rows = if (useTwoByTwo) standardProfiles.chunked(2) else listOf(standardProfiles)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rows.forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowItems.forEach { item ->
                                    val isPhysicallyActive = activeProfile.equals(item.id, ignoreCase = true)
                                    val isSelected = when {
                                        isDormant -> false
                                        isAutoProfile -> item.id == resolvedBaselineId
                                        else -> isPhysicallyActive
                                    }
                                    val animatedBgColor by animateColorAsState(
                                        targetValue = if (isSelected) item.containerColor.copy(alpha = 0.78f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        animationSpec = tween(durationMillis = 180),
                                        label = "mode_bg_${item.id}"
                                    )
                                    val animatedBorderColor by animateColorAsState(
                                        targetValue = if (isSelected) item.accentColor.copy(alpha = 0.65f) else BorderSubtle,
                                        animationSpec = tween(durationMillis = 180),
                                        label = "mode_border_${item.id}"
                                    )
                                    Surface(
                                        onClick = {
                                            if (item.id == "extreme" && !isPhysicallyActive) {
                                                onExtremeConfirmRequired()
                                            } else {
                                                viewModel.selectKernelPerformanceProfile(item.id, context, true)
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = animatedBgColor,
                                        border = BorderStroke(
                                            width = if (isSelected) 1.dp else 0.8.dp,
                                            color = animatedBorderColor
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 58.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 4.dp, vertical = 8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Icon(
                                                imageVector = item.icon,
                                                contentDescription = localizedUiText(item.label),
                                                tint = if (isSelected) item.onContainerColor else TextSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )

                                            Spacer(Modifier.height(4.dp))

                                            Text(
                                                text = item.label,
                                                color = if (isSelected) item.onContainerColor else TextPrimary,
                                                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                fontSize = 12.sp,
                                                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "liga 0, dlig 0, calt 0"),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Text(
                                                text = item.subtitle,
                                                color = if (isSelected) item.onContainerColor.copy(alpha = 0.84f) else TextTertiary,
                                                fontSize = 11.sp,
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

                // Active custom profile badge.
                val activeProfileObj = kernelProfileCatalog.profiles.firstOrNull { it.id == activeProfile }
                val isCustomActive = activeProfileObj != null && !activeProfileObj.builtIn
                if (isCustomActive && activeProfileObj != null) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = currentAccent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, currentAccent.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = currentAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Profil Kustom Aktif: ${activeProfileObj.name}",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Basis: ${activeProfileObj.baseProfile.uppercase()} • ${activeProfileObj.description.ifBlank { "Kustom Pengguna" }}",
                                    color = TextSecondary,
                                    fontSize = 11.sp,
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

private data class HeaderModeItem(
    val id: String,
    val label: String,
    val subtitle: String,
    val accentColor: Color,
    val containerColor: Color,
    val onContainerColor: Color,
    val icon: ImageVector
)

private fun formatHeaderSocLabel(rawSoc: String): String {
    val clean = rawSoc.trim()
    if (clean.isEmpty() || clean.equals("unknown", ignoreCase = true)) return ""
    val parenContent = Regex("\\(([^)]+)\\)").find(clean)?.groupValues?.getOrNull(1)?.trim()
    val candidate = (if (!parenContent.isNullOrBlank()) parenContent else clean)
        .removePrefix("Qualcomm ")
        .removePrefix("MediaTek ")
        .removePrefix("Samsung ")
        .removePrefix("Google ")
        .removePrefix("UNISOC ")
        .replace("Snapdragon ", "SD ")
        .trim()
    return candidate.ifBlank { clean }.take(18)
}

private fun Color.toHexLong(): Long {
    val a = (alpha * 255).toInt() and 0xFF
    val r = (red * 255).toInt() and 0xFF
    val g = (green * 255).toInt() and 0xFF
    val b = (blue * 255).toInt() and 0xFF
    return ((a.toLong() shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()) and 0xFFFFFFFFL
}
