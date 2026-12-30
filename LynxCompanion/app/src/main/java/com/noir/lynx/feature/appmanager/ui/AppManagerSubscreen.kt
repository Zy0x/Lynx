package com.noir.lynx.feature.appmanager.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.apps.CoreAppInfo
import com.noir.lynx.core.apps.LynxAppCatalog
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxModalBottomSheet
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.appmanager.model.AppLinkPackageEntry
import com.noir.lynx.feature.appmanager.model.AppManagerRoute
import com.noir.lynx.feature.appmanager.model.AppOpsEntry
import com.noir.lynx.feature.appmanager.model.BackgroundAppEntry
import com.noir.lynx.feature.appmanager.model.ExtensionHandlerEntry
import com.noir.lynx.feature.appmanager.model.StandbyBucket
import com.noir.lynx.feature.appmanager.model.StartupAppEntry
import com.noir.lynx.feature.appmanager.model.SystemRoleEntry
import com.noir.lynx.feature.settings.ui.SettingsGroupCard
import com.noir.lynx.feature.settings.ui.SettingsGroupLabel
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import kotlinx.coroutines.launch

/**
 * In-session Stale-While-Revalidate caches so returning to a sub-page displays
 * previously scanned data instantly without triggering heavy scans from the hub.
 */
internal class AppManagerSessionCache {
    var roles by mutableStateOf<List<SystemRoleEntry>?>(null)
    var extensions by mutableStateOf<List<ExtensionHandlerEntry>?>(null)
    var customExtensions by mutableStateOf<List<ExtensionHandlerEntry>>(emptyList())
    var webLinks by mutableStateOf<List<AppLinkPackageEntry>?>(null)
    var startupApps by mutableStateOf<List<StartupAppEntry>?>(null)
    var appOpsEntries by mutableStateOf<List<AppOpsEntry>?>(null)
    var backgroundEntries by mutableStateOf<List<BackgroundAppEntry>?>(null)
}

internal val SharedAppManagerSessionCache = AppManagerSessionCache()

/**
 * AppManagerSubscreen — Grouped Material 3 Hub matching `app_manager_1to1.html`.
 *
 * Strictly lazy: opening the hub NEVER scans boot receivers, App Ops, standby buckets,
 * freeze lists, or APK sizes. Only cached counts from [LynxAppCatalog] or previously
 * visited sub-pages are displayed until the user opens a sub-page or pulls to refresh.
 */
@Composable
fun AppManagerSubscreen(
    iconStyle: String,
    onBack: () -> Unit,
    onOpenTempCleaner: () -> Unit,
    onOpenArtManager: () -> Unit,
    onOpenAppInspector: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val en = AppLocale.isEnglish(context)
    val scope = rememberCoroutineScope()

    var route by remember { mutableStateOf(AppManagerRoute.HUB) }
    var showGuideSheet by remember { mutableStateOf(false) }
    var isRefreshingCatalog by remember { mutableStateOf(false) }
    val sessionCache = SharedAppManagerSessionCache

    LaunchedEffect(Unit) {
        LynxAppCatalog.ensureRegistered(context)
    }

    // Observe RAM cache only — zero disk/IPC scan triggered here
    val catalogApps by LynxAppCatalog.apps.collectAsState()

    BackHandler(enabled = route == AppManagerRoute.HUB) {
        if (showGuideSheet) {
            showGuideSheet = false
        } else {
            onBack()
        }
    }

    val screenBg = if (isDark) cs.background else cs.surfaceContainerHigh

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBg)
            .statusBarsPadding()
    ) {
        AnimatedContent(
            targetState = route,
            transitionSpec = {
                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
            },
            label = "app_manager_route"
        ) { currentRoute ->
            when (currentRoute) {
                AppManagerRoute.HUB -> {
                    AppManagerHubContent(
                        iconStyle = iconStyle,
                        en = en,
                        catalogApps = catalogApps,
                        sessionCache = sessionCache,
                        isRefreshing = isRefreshingCatalog,
                        onBack = onBack,
                        onOpenGuide = { showGuideSheet = true },
                        onRefreshHub = {
                            if (isRefreshingCatalog) return@AppManagerHubContent
                            isRefreshingCatalog = true
                            scope.launch {
                                LynxAppCatalog.getApps(context, forceRefresh = true)
                                isRefreshingCatalog = false
                                Toast.makeText(
                                    context,
                                    amL(en, "Katalog aplikasi diperbarui", "App catalog refreshed"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onNavigate = { target -> route = target },
                        onOpenTempCleaner = onOpenTempCleaner,
                        onOpenArtManager = onOpenArtManager,
                        onOpenAppInspector = onOpenAppInspector
                    )
                }

                AppManagerRoute.DEFAULTS -> {
                    DefaultsSubpage(
                        sessionCache = sessionCache,
                        en = en,
                        onBack = { route = AppManagerRoute.HUB }
                    )
                }

                AppManagerRoute.STARTUP -> {
                    StartupSubpage(
                        sessionCache = sessionCache,
                        en = en,
                        onBack = { route = AppManagerRoute.HUB },
                        onOpenPermissions = { route = AppManagerRoute.PERMS }
                    )
                }

                AppManagerRoute.PERMS -> {
                    PermissionsSubpage(
                        sessionCache = sessionCache,
                        en = en,
                        onBack = { route = AppManagerRoute.HUB }
                    )
                }

                AppManagerRoute.BACKGROUND -> {
                    BackgroundSubpage(
                        sessionCache = sessionCache,
                        en = en,
                        onBack = { route = AppManagerRoute.HUB }
                    )
                }

                AppManagerRoute.FREEZE -> {
                    FreezeSubpage(
                        catalogApps = catalogApps,
                        en = en,
                        onBack = { route = AppManagerRoute.HUB }
                    )
                }

                AppManagerRoute.APK_BACKUP -> {
                    ApkBackupSubpage(
                        catalogApps = catalogApps,
                        en = en,
                        onBack = { route = AppManagerRoute.HUB }
                    )
                }
            }
        }
    }

    if (showGuideSheet) {
        LynxModalBottomSheet(
            title = amL(en, "Panduan Manajer aplikasi", "App manager guide"),
            onDismiss = { showGuideSheet = false }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = settingsSheetCardColor(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = amL(en, "Pindai saat dibuka", "On-demand scanning"),
                                color = cs.onSurface,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = amL(
                                    en,
                                    "Setiap sub-halaman baru memindai paket ketika Anda membukanya agar tidak memperlambat aplikasi.",
                                    "Each sub-page scans only when opened so the app stays responsive."
                                ),
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp,
                                lineHeight = 16.5.sp
                            )
                        }
                        HorizontalDivider(
                            color = cs.outlineVariant.copy(alpha = 0.42f),
                            thickness = 0.6.dp
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = amL(en, "Perlindungan paket inti", "Core package guard"),
                                color = cs.onSurface,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = amL(
                                    en,
                                    "System UI, Telepon, SMS, Keyboard, dan Lynx dikunci otomatis agar perangkat tetap stabil.",
                                    "System UI, Phone, SMS, Keyboard, and Lynx are locked to keep the phone stable."
                                ),
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp,
                                lineHeight = 16.5.sp
                            )
                        }
                    }
                }

                FilledTonalButton(
                    onClick = { showGuideSheet = false },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        text = amL(en, "Mengerti", "Got it"),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun AppManagerHubContent(
    iconStyle: String,
    en: Boolean,
    catalogApps: List<CoreAppInfo>,
    sessionCache: AppManagerSessionCache,
    isRefreshing: Boolean,
    onBack: () -> Unit,
    onOpenGuide: () -> Unit,
    onRefreshHub: () -> Unit,
    onNavigate: (AppManagerRoute) -> Unit,
    onOpenTempCleaner: () -> Unit,
    onOpenArtManager: () -> Unit,
    onOpenAppInspector: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val isTonal = iconStyle.equals("tonal", ignoreCase = true)
    val dividerPad = if (isTonal) 66.dp else 54.dp
    val screenBg = if (isDark) cs.background else cs.surfaceContainerHigh
    val warnText = if (isDark) sem.warn else sem.onWarnContainer
    val safeText = if (isDark) sem.safe else sem.onSafeContainer
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val listState = rememberLazyListState()
    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 4 }
    }

    // Pure cached/static counts — zero heavy scanning on hub open
    val rolesCount = sessionCache.roles?.size
    val extsCount = sessionCache.extensions?.size?.plus(sessionCache.customExtensions.size)
    val defaultsVal = if (rolesCount != null && extsCount != null) "$rolesCount · $extsCount" else amL(en, "Siap", "Ready")

    val startupCached = sessionCache.startupApps
    val startupLimited = startupCached?.count { it.isPartiallyRestricted }
    val startupVal = when {
        startupLimited == null -> amL(en, "Siap", "Ready")
        startupLimited > 0 -> amL(en, "$startupLimited dibatasi", "$startupLimited limited")
        else -> amL(en, "Normal", "Normal")
    }
    val startupValColor = when {
        startupLimited == null -> cs.onSurfaceVariant
        startupLimited > 0 -> warnText
        else -> safeText
    }
    val startupTone = if ((startupLimited ?: 0) > 0) AmTone.WARN else AmTone.PRIMARY

    val opsCached = sessionCache.appOpsEntries
    val opsLimited = opsCached?.count { !it.core.isCoreProtected && it.deniedCount > 0 }
    val opsVal = when {
        opsLimited == null -> amL(en, "Standar", "Default")
        opsLimited > 0 -> amL(en, "$opsLimited dibatasi", "$opsLimited limited")
        else -> amL(en, "Standar", "Default")
    }
    val opsValColor = if ((opsLimited ?: 0) > 0) warnText else cs.onSurfaceVariant

    val bgCached = sessionCache.backgroundEntries
    val bgStrict = bgCached?.count {
        !it.core.isCoreProtected &&
            (it.bucket == StandbyBucket.RARE || it.bucket == StandbyBucket.RESTRICTED)
    }
    val bgVal = when {
        bgStrict == null -> amL(en, "Standar", "Default")
        bgStrict > 0 -> amL(en, "$bgStrict ketat", "$bgStrict strict")
        else -> amL(en, "Standar", "Default")
    }
    val bgValColor = if ((bgStrict ?: 0) > 0) safeText else cs.onSurfaceVariant

    val hasCatalog = catalogApps.isNotEmpty()
    val frozenCount = if (hasCatalog) {
        catalogApps.count { !it.isCoreProtected && (!it.isEnabled || it.isSuspended) }
    } else 0
    val freezeVal = when {
        !hasCatalog -> amL(en, "Siap", "Ready")
        else -> amL(en, "$frozenCount beku", "$frozenCount frozen")
    }
    val freezeValColor = if (frozenCount > 0) warnText else cs.onSurfaceVariant
    val freezeTone = if (frozenCount > 0) AmTone.WARN else AmTone.PRIMARY

    val userAppsCount = if (hasCatalog) catalogApps.count { !it.isSystem } else null
    val apkVal = if (userAppsCount != null) amL(en, "$userAppsCount aplikasi", "$userAppsCount apps") else amL(en, "Siap", "Ready")

    Column(modifier = Modifier.fillMaxSize()) {
        LynxSubscreenTopBar(
            title = amL(en, "Manajer aplikasi", "App manager"),
            subtitle = amL(en, "Default, startup, izin & paket", "Defaults, startup, permissions & packages"),
            onBack = onBack,
            backContentDescription = amL(en, "Kembali", "Back"),
            categoryIcon = Icons.Rounded.Apps,
            categoryAccent = cs.primary,
            containerColor = screenBg,
            showDivider = isScrolled,
            actions = {
                IconButton(
                    onClick = onOpenGuide,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = amL(en, "Panduan", "Guide"),
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        )
        LynxIndeterminateStrip(visible = isRefreshing)

        LynxPullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefreshHub,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp + navBottom)
            ) {
                // Group 1: Sistem & saat menyala
                item(key = "grp_system") {
                    SettingsGroupLabel(
                        text = amL(en, "Sistem & saat menyala", "System & startup"),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    SettingsGroupCard {
                        AppManagerHubRow(
                            title = amL(en, "Aplikasi default", "Default apps"),
                            subtitle = amL(en, "Peran, ekstensi & tautan", "Roles, files & links"),
                            icon = Icons.Rounded.Link,
                            isTonal = isTonal,
                            tone = AmTone.PRIMARY,
                            trailingText = defaultsVal,
                            trailingColor = cs.onSurfaceVariant,
                            onClick = { onNavigate(AppManagerRoute.DEFAULTS) }
                        )
                        SettingsInsetDivider(startPadding = dividerPad)
                        AppManagerHubRow(
                            title = amL(en, "Aplikasi startup", "Startup apps"),
                            subtitle = amL(en, "Atur pemicu saat perangkat menyala", "Control boot receivers safely"),
                            icon = Icons.Rounded.PowerSettingsNew,
                            isTonal = isTonal,
                            tone = startupTone,
                            trailingText = startupVal,
                            trailingColor = startupValColor,
                            onClick = { onNavigate(AppManagerRoute.STARTUP) }
                        )
                    }
                }

                // Group 2: Privasi & latar belakang
                item(key = "grp_privacy") {
                    SettingsGroupLabel(
                        text = amL(en, "Privasi & latar belakang", "Privacy & background")
                    )
                    SettingsGroupCard {
                        AppManagerHubRow(
                            title = amL(en, "Izin lanjutan", "Advanced permissions"),
                            subtitle = amL(en, "Lokasi, kamera, mikrofon & izin khusus", "Location, camera, mic & special access"),
                            icon = Icons.Rounded.Shield,
                            isTonal = isTonal,
                            tone = AmTone.PRIMARY,
                            trailingText = opsVal,
                            trailingColor = opsValColor,
                            onClick = { onNavigate(AppManagerRoute.PERMS) }
                        )
                        SettingsInsetDivider(startPadding = dividerPad)
                        AppManagerHubRow(
                            title = amL(en, "Aktivitas latar", "Background activity"),
                            subtitle = amL(en, "Prioritas siaga & hemat daya", "Standby priority & battery saving"),
                            icon = Icons.Rounded.DarkMode,
                            isTonal = isTonal,
                            tone = AmTone.PRIMARY,
                            trailingText = bgVal,
                            trailingColor = bgValColor,
                            onClick = { onNavigate(AppManagerRoute.BACKGROUND) }
                        )
                    }
                }

                // Group 3: Paket & pencadangan
                item(key = "grp_packages") {
                    SettingsGroupLabel(
                        text = amL(en, "Paket & pencadangan", "Packages & backup")
                    )
                    SettingsGroupCard {
                        AppManagerHubRow(
                            title = amL(en, "Bekukan aplikasi", "Freeze apps"),
                            subtitle = amL(en, "Nonaktifkan sementara & simpan daftar", "Disable safely & back up list"),
                            icon = Icons.Rounded.AcUnit,
                            isTonal = isTonal,
                            tone = freezeTone,
                            trailingText = freezeVal,
                            trailingColor = freezeValColor,
                            onClick = { onNavigate(AppManagerRoute.FREEZE) }
                        )
                        SettingsInsetDivider(startPadding = dividerPad)
                        AppManagerHubRow(
                            title = amL(en, "Cadangan APK", "APK backup"),
                            subtitle = amL(en, "Simpan APK & split ke /sdcard/Lynx/", "Save APK & splits to /sdcard/Lynx/"),
                            icon = Icons.Rounded.Inventory2,
                            isTonal = isTonal,
                            tone = AmTone.PRIMARY,
                            trailingText = apkVal,
                            trailingColor = cs.onSurfaceVariant,
                            onClick = { onNavigate(AppManagerRoute.APK_BACKUP) }
                        )
                    }
                }

                // Group 4: Pintasan terkait
                item(key = "grp_shortcuts") {
                    SettingsGroupLabel(
                        text = amL(en, "Pintasan terkait", "Related shortcuts")
                    )
                    SettingsGroupCard {
                        AppManagerHubRow(
                            title = amL(en, "Cache aplikasi", "App cache"),
                            subtitle = amL(en, "Buka di Pemeliharaan sistem", "Opens in System maintenance"),
                            icon = Icons.Rounded.CleaningServices,
                            isTonal = isTonal,
                            tone = AmTone.PRIMARY,
                            trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                            onClick = onOpenTempCleaner
                        )
                        SettingsInsetDivider(startPadding = dividerPad)
                        AppManagerHubRow(
                            title = amL(en, "Kompilasi aplikasi (ART)", "App compilation (ART)"),
                            subtitle = amL(en, "Buka di Pemeliharaan sistem", "Opens in System maintenance"),
                            icon = Icons.Rounded.Bolt,
                            isTonal = isTonal,
                            tone = AmTone.PRIMARY,
                            trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                            onClick = onOpenArtManager
                        )
                        SettingsInsetDivider(startPadding = dividerPad)
                        AppManagerHubRow(
                            title = amL(en, "Inspeksi teknis paket", "Package technical details"),
                            subtitle = amL(en, "Buka di Info Perangkat · App Inspector", "Opens in Device Info · App Inspector"),
                            icon = Icons.Rounded.Info,
                            isTonal = isTonal,
                            tone = AmTone.PRIMARY,
                            trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                            onClick = onOpenAppInspector
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppManagerHubRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isTonal: Boolean,
    tone: AmTone,
    onClick: () -> Unit,
    trailingText: String? = null,
    trailingColor: Color? = null,
    trailingIcon: ImageVector = Icons.Rounded.ChevronRight
) {
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current

    val iconFg = when (tone) {
        AmTone.OK -> if (isDark) sem.safe else sem.onSafeContainer
        AmTone.WARN -> if (isDark) sem.warn else sem.onWarnContainer
        AmTone.ERR -> cs.error
        AmTone.PRIMARY -> if (isTonal) cs.primary else cs.onSurfaceVariant
        AmTone.NEUTRAL -> cs.onSurfaceVariant
    }
    val boxBg = when (tone) {
        AmTone.OK -> sem.safe.copy(alpha = 0.14f)
        AmTone.WARN -> sem.warn.copy(alpha = 0.14f)
        AmTone.ERR -> cs.errorContainer.copy(alpha = 0.72f)
        AmTone.PRIMARY -> cs.primary.copy(alpha = 0.13f)
        AmTone.NEUTRAL -> cs.surfaceContainerHighest.copy(alpha = 0.75f)
    }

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
                    .background(boxBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconFg,
                    modifier = Modifier.size(19.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier.size(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconFg,
                    modifier = Modifier.size(21.dp)
                )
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
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!trailingText.isNullOrBlank()) {
            val valColor = trailingColor ?: cs.onSurfaceVariant
            Text(
                text = trailingText,
                color = valColor,
                fontSize = 12.sp,
                fontWeight = if (valColor == cs.onSurfaceVariant) FontWeight.Medium else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Icon(
            imageVector = trailingIcon,
            contentDescription = null,
            tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
            modifier = Modifier.size(18.dp)
        )
    }
}
