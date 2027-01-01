package com.noir.lynx.feature.hud.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.data.LynxGraphicsEngineRepository
import com.noir.lynx.data.LynxUiState
import com.noir.lynx.ui.LynxViewModel
import com.noir.lynx.ui.loadPerAppGraphicsRules
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.controls.LynxSlider
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.hud.addins.HudNotificationGlow
import com.noir.lynx.feature.hud.addins.MagicPointCodec
import com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine
import com.noir.lynx.feature.hud.combo.MacroComboCodec
import com.noir.lynx.feature.hud.data.*
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Category taxonomy for the standalone Lynx Add-ons Hub in Pusat Tuning.
 */
enum class LynxAddonCategory(
    val id: String,
    val label: String,
    val icon: ImageVector
) {
    ALL("all", "Semua", Icons.Default.Apps),
    AUTOMATION("automation", "Otomasi & Input", Icons.Default.FastForward),
    GRAPHICS("graphics", "Grafis & Unlocker", Icons.Default.SportsEsports),
    FOCUS("focus", "Fokus & Layar", Icons.Default.NotificationsActive),
    NETWORK_POWER("network_power", "Jaringan & Daya", Icons.Default.Bolt),
    UTILITIES("utilities", "Utilitas", Icons.Default.Build)
}

private data class LynxAddonCatalogItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: LynxAddonCategory,
    val icon: ImageVector,
    val hasDetailScreen: Boolean
)

private val BUILTIN_ADDON_CATALOG = listOf(
    LynxAddonCatalogItem(
        id = "autoskip",
        title = "Auto-Skip Dialog Game",
        subtitle = "Deteksi dialog 2D otomatis, interval kustom & target game",
        category = LynxAddonCategory.AUTOMATION,
        icon = Icons.Default.FastForward,
        hasDetailScreen = true
    ),
    LynxAddonCatalogItem(
        id = "glow",
        title = "Kilau Notifikasi (Edge Glow)",
        subtitle = "Cahaya tepi bezel saat pesan masuk ketika bermain game",
        category = LynxAddonCategory.FOCUS,
        icon = Icons.Default.NotificationsActive,
        hasDetailScreen = true
    ),
    LynxAddonCatalogItem(
        id = "combo",
        title = "Kombo & Makro Sentuh",
        subtitle = "Kelola preset makro, jeda ulang & impor/ekspor kode TouchShare",
        category = LynxAddonCategory.AUTOMATION,
        icon = Icons.Default.TouchApp,
        hasDetailScreen = true
    ),
    LynxAddonCatalogItem(
        id = "zonetouch",
        title = "Zona Sentuh & Respons",
        subtitle = "Naikkan laju baca layar & uji sentuh langsung di menu ini",
        category = LynxAddonCategory.AUTOMATION,
        icon = Icons.Default.Gamepad,
        hasDetailScreen = true
    ),
    LynxAddonCatalogItem(
        id = "focus_shield",
        title = "Mode Fokus & Blokir Notifikasi",
        subtitle = "Aktif saat game berjalan (bawaan global) & uji DND 3 detik",
        category = LynxAddonCategory.FOCUS,
        icon = Icons.Default.NotificationsOff,
        hasDetailScreen = true
    ),
    LynxAddonCatalogItem(
        id = "awake_brightness",
        title = "Kunci Kecerahan & Tetap Menyala",
        subtitle = "Jaga layar menyala & kunci kecerahan saat sesi game berjalan",
        category = LynxAddonCategory.FOCUS,
        icon = Icons.Default.BrightnessHigh,
        hasDetailScreen = true
    ),
    LynxAddonCatalogItem(
        id = "net_stabilizer",
        title = "Penstabil Jaringan & Wi-Fi",
        subtitle = "Wi-Fi latensi rendah, TCP anti-antrean & uji ping langsung",
        category = LynxAddonCategory.NETWORK_POWER,
        icon = Icons.Default.NetworkCheck,
        hasDetailScreen = true
    ),
    LynxAddonCatalogItem(
        id = "bypass_session",
        title = "Bypass Charging (Pintasan)",
        subtitle = "Buka pengaturan Bypass & arus di Baterai & Pengisian",
        category = LynxAddonCategory.NETWORK_POWER,
        icon = Icons.Default.BatteryChargingFull,
        hasDetailScreen = false
    ),
    LynxAddonCatalogItem(
        id = "cooldown_timer",
        title = "Timer Pengingat Cooldown",
        subtitle = "Kustomisasi 4 slot preset timer sidebar & tes getar peringatan",
        category = LynxAddonCategory.UTILITIES,
        icon = Icons.Default.Timer,
        hasDetailScreen = true
    ),
    LynxAddonCatalogItem(
        id = "game_unlocker",
        title = "Game Unlocker & FPS Boost",
        subtitle = "Modul Zygisk 3 tingkat, profil perangkat & batas FPS game",
        category = LynxAddonCategory.GRAPHICS,
        icon = Icons.Default.SportsEsports,
        hasDetailScreen = true
    ),
    LynxAddonCatalogItem(
        id = "magic_box",
        title = "Ketuk Otomatis (Auto-Tap)",
        subtitle = "Atur titik ketuk & interval (jalankan lewat Sidebar → Combo)",
        category = LynxAddonCategory.UTILITIES,
        icon = Icons.Default.AutoFixHigh,
        hasDetailScreen = true
    ),
    LynxAddonCatalogItem(
        id = "recorder",
        title = "Perekam Layar",
        subtitle = "Rekam gameplay 720p–Asli, audio game/mic & sembunyikan HUD",
        category = LynxAddonCategory.UTILITIES,
        icon = Icons.Default.Videocam,
        hasDetailScreen = true
    ),
    LynxAddonCatalogItem(
        id = "floating",
        title = "Jendela Apung & Pintasan",
        subtitle = "Buka aplikasi di jendela virtual & atur daftar dock",
        category = LynxAddonCategory.UTILITIES,
        icon = Icons.Default.PictureInPicture,
        hasDetailScreen = true
    )
)

internal fun addonModuleCount(): Int = BUILTIN_ADDON_CATALOG.count { it.hasDetailScreen }

internal fun hasNotificationListenerAccess(context: Context): Boolean = runCatching {
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
}.getOrDefault(false)

internal fun countActiveAddons(prefs: HudPreferences, hasNotifAccess: Boolean = true): Int {
    val activeCombos = MacroComboCodec.parseList(prefs.macroCombosRaw).count { it.enabled }
    return (if (prefs.autoSkipEnabled) 1 else 0) +
        (if (prefs.glowEnabled && hasNotifAccess) 1 else 0) +
        (if (activeCombos > 0) 1 else 0) +
        (if (prefs.touchEsportsEnabled) 1 else 0) +
        (if (prefs.netTurboEnabled) 1 else 0) +
        (if (prefs.focusAutoSession) 1 else 0) +
        (if (prefs.awakeAutoSession || prefs.brightnessLockAutoSession) 1 else 0)
}

internal fun addonDetailHeader(id: String?): Pair<String, String>? = when (id) {
    "autoskip" -> "Auto-Skip Dialog Game" to "Kecepatan Ketukan, Narasi & Game Target"
    "glow" -> "Kilau Notifikasi (Edge Glow)" to "Cahaya Tepi Layar & Akses Notifikasi"
    "combo" -> "Kombo & Makro Sentuh" to "Preset Makro, Jeda Ulang & TouchShare"
    "zonetouch" -> "Zona Sentuh & Respons" to "Respons Sentuh & Uji Sentuh Langsung"
    "net_stabilizer" -> "Penstabil Jaringan & Wi-Fi" to "Wi-Fi Latensi Rendah, TCP & Uji Ping"
    "magic_box" -> "Ketuk Otomatis (Auto-Tap)" to "Titik Ketuk Otomatis & Interval Siklus"
    "focus_shield" -> "Mode Fokus & Blokir Notifikasi" to "Preferensi Sesi Game & Uji DND Aman"
    "awake_brightness" -> "Kunci Kecerahan & Tetap Menyala" to "Otomasi Layar Menyala Saat Sesi Game"
    "cooldown_timer" -> "Timer Pengingat Cooldown" to "Kustomisasi Slot Preset & Tes Getar"
    "game_unlocker" -> "Game Unlocker & FPS Boost" to "Modul Zygisk 3 Tingkat & Batas FPS Game"
    "recorder" -> "Perekam Layar" to "Kualitas, Sumber Audio & Sembunyikan HUD"
    "floating" -> "Jendela Apung & Pintasan" to "Mesin Virtual, Batas Jendela & Daftar Dock"
    else -> null
}

private val DETAIL_ADDON_IDS = setOf(
    "autoskip", "glow", "combo", "zonetouch", "net_stabilizer",
    "magic_box", "focus_shield", "awake_brightness", "cooldown_timer", "game_unlocker",
    "recorder", "floating"
)

/**
 * Full-screen Hub for Lynx Add-ons in Pusat Tuning:
 * Master catalog grouped by category + exclusive configurable & safely testable views.
 */
@Composable
fun AddonsHubSubscreen(
    activeAddonId: String?,
    onSelectAddon: (String?) -> Unit,
    isHudActive: Boolean,
    onOpenEngine: () -> Unit,
    subscreenFling: FlingBehavior,
    modifier: Modifier = Modifier,
    onOpenCharging: () -> Unit = {},
    uiState: LynxUiState? = null,
    viewModel: LynxViewModel? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val store = remember(context) { HudPreferencesStore(context) }
    val prefs by store.changes.collectAsState(initial = store.read())

    var hasNotifAccess by remember {
        mutableStateOf(hasNotificationListenerAccess(context))
    }
    var hasCustomPillPos by remember { mutableStateOf(store.hasCustomAutoSkipPillPosition()) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotifAccess = hasNotificationListenerAccess(context)
                hasCustomPillPos = store.hasCustomAutoSkipPillPosition()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = activeAddonId != null) {
        onSelectAddon(null)
    }

    AnimatedContent(
        targetState = activeAddonId,
        modifier = modifier.fillMaxSize(),
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally(animationSpec = tween(220)) { it / 3 } + fadeIn(animationSpec = tween(180)))
                    .togetherWith(slideOutHorizontally(animationSpec = tween(180)) { -it / 3 } + fadeOut(animationSpec = tween(140)))
            } else {
                (slideInHorizontally(animationSpec = tween(220)) { -it / 3 } + fadeIn(animationSpec = tween(180)))
                    .togetherWith(slideOutHorizontally(animationSpec = tween(180)) { it / 3 } + fadeOut(animationSpec = tween(140)))
            }
        },
        label = "AddonsHubDetailTransition"
    ) { currentAddon ->
        if (currentAddon != null && currentAddon in DETAIL_ADDON_IDS) {
            LazyColumn(
                flingBehavior = subscreenFling,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "${currentAddon}_top") { Spacer(Modifier.height(4.dp)) }
                item(key = "${currentAddon}_body") {
                    when (currentAddon) {
                        "autoskip" -> AutoSkipDetailContent(
                            prefs = prefs,
                            store = store,
                            context = context,
                            hasCustomPillPos = hasCustomPillPos,
                            onResetPillPos = {
                                store.resetAutoSkipPillPosition()
                                hasCustomPillPos = false
                            }
                        )
                        "glow" -> NotificationGlowDetailContent(
                            prefs = prefs,
                            store = store,
                            context = context,
                            hasNotifAccess = hasNotifAccess,
                            onOpenNotifSettings = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        )
                        "combo" -> ComboAddonDetailContent(prefs = prefs, store = store, context = context)
                        "zonetouch" -> ZoneTouchAddonDetailContent(prefs = prefs, store = store, context = context)
                        "net_stabilizer" -> NetworkAddonDetailContent(prefs = prefs, store = store, context = context)
                        "magic_box" -> MagicBoxAddonDetailContent(prefs = prefs, store = store)
                        "focus_shield" -> FocusAddonDetailContent(prefs = prefs, store = store, context = context)
                        "awake_brightness" -> AwakeAddonDetailContent(prefs = prefs, store = store, context = context)
                        "cooldown_timer" -> TimerAddonDetailContent(prefs = prefs, store = store, context = context)
                        "game_unlocker" -> if (uiState != null && viewModel != null) {
                            GameUnlockerAddonDetailContent(uiState = uiState, viewModel = viewModel, context = context)
                        } else {
                            Text(
                                text = "Data sistem belum siap. Kembali ke katalog lalu buka ulang modul ini.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                        "recorder" -> HudRecorderMasterCard(context = context)
                        "floating" -> HudFloatingSettings(prefs = prefs, store = store)
                    }
                }
                item(key = "${currentAddon}_bottom") {
                    Spacer(Modifier.height(24.dp).navigationBarsPadding())
                }
            }
        } else {
            AddonsCatalogView(
                prefs = prefs,
                store = store,
                hasNotifAccess = hasNotifAccess,
                isHudActive = isHudActive,
                onOpenEngine = onOpenEngine,
                onOpenCharging = onOpenCharging,
                onOpenAddon = onSelectAddon,
                subscreenFling = subscreenFling,
                uiState = uiState,
                viewModel = viewModel
            )
        }
    }
}

@Composable
private fun AddonsCatalogView(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    hasNotifAccess: Boolean,
    isHudActive: Boolean,
    onOpenEngine: () -> Unit,
    onOpenCharging: () -> Unit,
    onOpenAddon: (String) -> Unit,
    subscreenFling: FlingBehavior,
    uiState: LynxUiState? = null,
    viewModel: LynxViewModel? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val context = LocalContext.current
    val labRepo = remember(context) { HudLabRepository(context) }
    var bypassStatus by remember { mutableStateOf(HudBypassStatus()) }
    var unlockerMasterOn by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        viewModel?.loadPerAppGraphicsRules(context)
        bypassStatus = runCatching { labRepo.probeBypass() }.getOrDefault(HudBypassStatus())
        unlockerMasterOn = runCatching { LynxGraphicsEngineRepository.readUnlockerMasterEnabled() }.getOrDefault(true)
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategoryId by rememberSaveable { mutableStateOf(LynxAddonCategory.ALL.id) }

    val selectedCategory = remember(selectedCategoryId) {
        LynxAddonCategory.entries.firstOrNull { it.id == selectedCategoryId } ?: LynxAddonCategory.ALL
    }

    val filteredItems = remember(searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        BUILTIN_ADDON_CATALOG.filter { item ->
            val catMatch = selectedCategory == LynxAddonCategory.ALL || item.category == selectedCategory
            val textMatch = q.isEmpty() ||
                item.title.lowercase().contains(q) ||
                item.subtitle.lowercase().contains(q)
            catMatch && textMatch
        }
    }

    val groupedItems = remember(filteredItems) {
        LynxAddonCategory.entries
            .filter { it != LynxAddonCategory.ALL }
            .mapNotNull { cat ->
                val list = filteredItems.filter { it.category == cat }
                if (list.isEmpty()) null else cat to list
            }
    }

    val combos = remember(prefs.macroCombosRaw) { MacroComboCodec.parseList(prefs.macroCombosRaw) }
    val magicPoints = remember(prefs.magicPointsRaw) { MagicPointCodec.parsePoints(prefs.magicPointsRaw) }
    val activeCombosCount = combos.count { it.enabled }
    val activeConfiguredCount = countActiveAddons(prefs = prefs, hasNotifAccess = hasNotifAccess)

    LazyColumn(
        flingBehavior = subscreenFling,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "catalog_top") { Spacer(Modifier.height(4.dp)) }

        // 1. Summary & Engine Readiness Banner
        item(key = "catalog_hero") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Katalog Ekstensi",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = "$activeConfiguredCount aktif · ${addonModuleCount()} ekstensi · 1 pintasan",
                                fontSize = 11.5.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                        }

                        Surface(
                            onClick = onOpenEngine,
                            shape = CircleShape,
                            color = if (isHudActive) semantic.safe.copy(alpha = 0.16f) else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                0.7.dp,
                                if (isHudActive) semantic.safe.copy(alpha = 0.5f) else colorScheme.outlineVariant.copy(alpha = 0.6f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (isHudActive) semantic.safe else colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                                )
                                Text(
                                    text = if (isHudActive) "Engine Aktif" else "Engine Siaga",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isHudActive) semantic.safe else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    LynxSearchField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Cari add-on (Auto-Skip, Combo, Glow...)",
                        accentColor = colorScheme.primary
                    )

                    // Category Filter Strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LynxAddonCategory.entries.forEach { cat ->
                            val isSelected = selectedCategory == cat
                            Surface(
                                onClick = { selectedCategoryId = cat.id },
                                shape = CircleShape,
                                color = if (isSelected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    if (isSelected) 1.dp else 0.7.dp,
                                    if (isSelected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
                                ),
                                modifier = Modifier.heightIn(min = 44.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = cat.icon,
                                        contentDescription = null,
                                        tint = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = cat.label,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (groupedItems.isEmpty()) {
            item(key = "catalog_empty") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SearchOff,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = "Add-on \"$searchQuery\" tidak ditemukan",
                            fontSize = 12.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            groupedItems.forEach { (category, list) ->
                item(key = "cat_hdr_${category.id}") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = category.label,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary
                        )
                        Text(
                            text = "${list.size} modul",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }

                items(list, key = { "addon_${it.id}" }) { item ->
                    when (item.id) {
                        "autoskip" -> AddonCatalogInteractiveCard(
                            item = item,
                            checked = prefs.autoSkipEnabled,
                            statusPill = if (prefs.autoSkipEnabled) "${prefs.autoSkipSpeedMs} ms • Aktif" else "Nonaktif",
                            highlighted = prefs.autoSkipEnabled,
                            onCheckedChange = store::setAutoSkipEnabled,
                            onOpenDetail = { onOpenAddon("autoskip") }
                        )
                        "glow" -> AddonCatalogInteractiveCard(
                            item = item,
                            checked = prefs.glowEnabled,
                            statusPill = when {
                                !prefs.glowEnabled -> "Nonaktif"
                                hasNotifAccess -> "Terhubung"
                                else -> "Butuh Izin"
                            },
                            highlighted = prefs.glowEnabled && hasNotifAccess,
                            onCheckedChange = store::setGlowEnabled,
                            onOpenDetail = { onOpenAddon("glow") }
                        )
                        "zonetouch" -> AddonCatalogInteractiveCard(
                            item = item,
                            checked = prefs.touchEsportsEnabled,
                            statusPill = if (prefs.touchEsportsEnabled) "Aktif · Uji Sentuh" else "Nonaktif",
                            highlighted = prefs.touchEsportsEnabled,
                            onCheckedChange = store::setTouchEsportsEnabled,
                            onOpenDetail = { onOpenAddon("zonetouch") }
                        )
                        "net_stabilizer" -> AddonCatalogInteractiveCard(
                            item = item,
                            checked = prefs.netTurboEnabled,
                            statusPill = if (prefs.netTurboEnabled) "Turbo Aktif · Uji Ping" else "Nonaktif · Uji Ping",
                            highlighted = prefs.netTurboEnabled,
                            onCheckedChange = store::setNetTurboEnabled,
                            onOpenDetail = { onOpenAddon("net_stabilizer") }
                        )
                        "focus_shield" -> AddonCatalogInteractiveCard(
                            item = item,
                            checked = prefs.focusAutoSession,
                            statusPill = if (prefs.focusAutoSession) "Auto Saat Game • Lv ${prefs.focusAutoLevel}" else "Manual • Uji 3d",
                            highlighted = prefs.focusAutoSession,
                            onCheckedChange = store::setFocusAutoSession,
                            onOpenDetail = { onOpenAddon("focus_shield") }
                        )
                        "combo" -> AddonCatalogDetailCard(
                            item = item,
                            badgeText = if (activeCombosCount > 0) "$activeCombosCount aktif • ${combos.size} slot" else "${combos.size} slot tersimpan",
                            highlighted = activeCombosCount > 0,
                            isShortcut = false,
                            onClick = { onOpenAddon("combo") }
                        )
                        "awake_brightness" -> {
                            val awakeAny = prefs.awakeAutoSession || prefs.brightnessLockAutoSession
                            AddonCatalogDetailCard(
                                item = item,
                                badgeText = if (awakeAny) "Auto Saat Sesi Game" else "Manual Sesi",
                                highlighted = awakeAny,
                                isShortcut = false,
                                onClick = { onOpenAddon("awake_brightness") }
                            )
                        }
                        "cooldown_timer" -> AddonCatalogDetailCard(
                            item = item,
                            badgeText = prefs.timerPresetsSec.joinToString(" · ") { formatTimerPresetLabel(it) },
                            highlighted = false,
                            isShortcut = false,
                            onClick = { onOpenAddon("cooldown_timer") }
                        )
                        "game_unlocker" -> {
                            val unlockRuleCount = uiState?.perAppGraphicsRules?.count {
                                (it.fpsUnlockPreset.isNotBlank() && it.fpsUnlockPreset != "none") ||
                                    it.unlockOverlayFps > 0
                            } ?: 0
                            val forcedFps = uiState?.forcedFpsUnlockerHz ?: 0
                            val badge = when {
                                !unlockerMasterOn && forcedFps == 0 -> "Stealth (Mati)"
                                unlockRuleCount > 0 && forcedFps > 0 -> "$unlockRuleCount Game • ${forcedFps} FPS"
                                forcedFps > 0 -> "Global ${forcedFps} FPS"
                                unlockRuleCount > 0 -> "$unlockRuleCount Game Aktif"
                                else -> "Zygisk v3 · Nonaktif"
                            }
                            AddonCatalogDetailCard(
                                item = item,
                                badgeText = badge,
                                highlighted = (unlockerMasterOn && unlockRuleCount > 0) || forcedFps > 0,
                                isShortcut = false,
                                onClick = { onOpenAddon("game_unlocker") }
                            )
                        }
                        "magic_box" -> AddonCatalogDetailCard(
                            item = item,
                            badgeText = "${magicPoints.size} titik • ${prefs.magicIntervalMs} ms",
                            highlighted = false,
                            isShortcut = false,
                            onClick = { onOpenAddon("magic_box") }
                        )
                        "recorder" -> AddonCatalogDetailCard(
                            item = item,
                            badgeText = "720p–Asli · Stealth",
                            highlighted = false,
                            isShortcut = false,
                            onClick = { onOpenAddon("recorder") }
                        )
                        "floating" -> {
                            val mode = if (prefs.floatingEngine == "standalone") "Virtual" else "ROM"
                            AddonCatalogDetailCard(
                                item = item,
                                badgeText = if (prefs.floatingEnabled) "Aktif · $mode" else "Nonaktif",
                                highlighted = prefs.floatingEnabled,
                                isShortcut = false,
                                onClick = { onOpenAddon("floating") }
                            )
                        }
                        "bypass_session" -> {
                            val chgCaps = uiState?.chargingCapabilities
                            val chipShort = bypassStatus.chipSummary
                                .substringBefore(" (")
                                .trim()
                                .ifBlank { "Kernel" }
                            val chipLabel = when {
                                bypassStatus.active -> "Bypass Aktif"
                                chgCaps != null && !chgCaps.hasDedicatedHwBypass -> "Lapis 2 · Buka Daya"
                                bypassStatus.capability == HudCapability.READY -> "Siap · $chipShort"
                                bypassStatus.capability == HudCapability.NEEDS_ROOT -> "Perlu Root"
                                bypassStatus.capability == HudCapability.CHECKING -> "Memeriksa..."
                                else -> "Buka Pengisian Daya"
                            }
                            AddonCatalogDetailCard(
                                item = item,
                                badgeText = chipLabel,
                                highlighted = bypassStatus.active || bypassStatus.enabled,
                                isShortcut = true,
                                onClick = onOpenCharging
                            )
                        }
                    }
                }
            }
        }

        item(key = "catalog_bottom") {
            Spacer(Modifier.height(24.dp).navigationBarsPadding())
        }
    }
}

@Composable
private fun AddonCatalogInteractiveCard(
    item: LynxAddonCatalogItem,
    checked: Boolean,
    statusPill: String,
    highlighted: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onOpenDetail: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onOpenDetail,
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(
            if (highlighted) 1.dp else 0.8.dp,
            if (highlighted) colorScheme.primary.copy(alpha = 0.5f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(if (highlighted) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.title,
                    tint = if (highlighted) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = item.title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.subtitle,
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 14.5.sp
                )
                Surface(
                    shape = CircleShape,
                    color = if (highlighted) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = statusPill,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (highlighted) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.heightIn(min = 48.dp)
            )

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = com.noir.lynx.core.locale.localizedUiText("Buka pengaturan ${item.title}"),
                tint = colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun AddonCatalogDetailCard(
    item: LynxAddonCatalogItem,
    badgeText: String,
    highlighted: Boolean,
    isShortcut: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(
            if (highlighted) 1.dp else 0.7.dp,
            if (highlighted) colorScheme.primary.copy(alpha = 0.5f) else colorScheme.outlineVariant.copy(alpha = 0.65f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(if (highlighted) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.title,
                    tint = if (highlighted) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = item.title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.subtitle,
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 14.5.sp
                )
                Surface(
                    shape = CircleShape,
                    color = if (highlighted) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (highlighted) colorScheme.onPrimaryContainer else colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            Icon(
                imageVector = if (isShortcut) Icons.AutoMirrored.Filled.OpenInNew else Icons.Default.ChevronRight,
                contentDescription = item.title,
                tint = colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// ============================================================
// EXCLUSIVE DETAIL 1: AUTO-SKIP GENSHIN & DIALOG
// ============================================================
@Composable
private fun AutoSkipDetailContent(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context,
    hasCustomPillPos: Boolean,
    onResetPillPos: () -> Unit
) {
    var showAddGameDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AutoSkipHeroCard(prefs = prefs, onToggle = store::setAutoSkipEnabled)
        AutoSkipTuningCard(prefs = prefs, store = store)
        AutoSkipGamesCard(
            customPackages = prefs.autoSkipCustomPackages,
            context = context,
            onOpenPicker = { showAddGameDialog = true },
            onRemovePackage = { pkg -> store.setAutoSkipCustomPackages(prefs.autoSkipCustomPackages - pkg) }
        )
        AutoSkipPillLayoutCard(
            hasCustomPosition = hasCustomPillPos,
            onResetPosition = onResetPillPos
        )
    }

    if (showAddGameDialog) {
        AddCustomAutoSkipGameDialog(
            context = context,
            existingCustom = prefs.autoSkipCustomPackages,
            onAdd = { pkg ->
                store.setAutoSkipCustomPackages(prefs.autoSkipCustomPackages + pkg)
                showAddGameDialog = false
            },
            onDismiss = { showAddGameDialog = false }
        )
    }
}

// ============================================================
// EXCLUSIVE DETAIL 2: KILAU NOTIFIKASI (EDGE GLOW)
// ============================================================
@Composable
private fun NotificationGlowDetailContent(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context,
    hasNotifAccess: Boolean,
    onOpenNotifSettings: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val colorsList = listOf(
        Triple(0, "Cyan Neon", Color(0xFF00E6BA)),
        Triple(1, "Biru Elektrik", Color(0xFF409CFF)),
        Triple(2, "Amber Hangat", Color(0xFFFFB45C))
    )
    val activeSwatch = colorsList.firstOrNull { it.first == prefs.glowColorIndex }?.third ?: Color(0xFF00E6BA)
    var previewPulsing by remember { mutableStateOf(false) }
    val pulseAlpha by animateFloatAsState(
        targetValue = if (previewPulsing) 1f else 0f,
        animationSpec = tween(durationMillis = if (previewPulsing) 220 else 450),
        label = "glow_card_preview"
    )
    LaunchedEffect(previewPulsing) {
        if (previewPulsing) {
            delay(1100L)
            previewPulsing = false
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Hero Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(
                if (previewPulsing) 2.5.dp else 1.dp,
                if (previewPulsing) activeSwatch.copy(alpha = pulseAlpha.coerceAtLeast(0.45f))
                else if (prefs.glowEnabled) colorScheme.primary.copy(alpha = 0.5f)
                else colorScheme.outlineVariant.copy(alpha = 0.7f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (prefs.glowEnabled) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = com.noir.lynx.core.locale.localizedUiText("Kilau Notifikasi"),
                            tint = if (prefs.glowEnabled) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Kilau Notifikasi (Edge Glow)",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = if (prefs.glowEnabled) "Aktif • Berpendar di tepi layar saat pesan masuk" else "Nonaktif",
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = prefs.glowEnabled,
                    onCheckedChange = store::setGlowEnabled,
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        // 2. Color Palette Picker + Live Test Trigger
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Warna Efek Pendaran",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    colorsList.forEach { (idx, name, swatch) ->
                        val selected = prefs.glowColorIndex == idx
                        Surface(
                            onClick = { store.setGlowColorIndex(idx) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) swatch.copy(alpha = 0.16f) else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (selected) 1.2.dp else 0.7.dp,
                                if (selected) swatch else colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = name,
                                    fontSize = 11.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                FilledTonalButton(
                    onClick = {
                        previewPulsing = true
                        if (Settings.canDrawOverlays(context)) {
                            HudNotificationGlow(context).pulse(prefs.glowColorIndex)
                        } else {
                            Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Pratinjau kartu dipicu • Aktifkan izin overlay untuk pendaran bezel penuh"), Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Tes Kilau Layar Sekarang", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 3. Notification Listener Permission Status
        Surface(
            onClick = onOpenNotifSettings,
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(
                0.8.dp,
                if (hasNotifAccess) semantic.safe.copy(alpha = 0.45f) else semantic.warn.copy(alpha = 0.55f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = if (hasNotifAccess) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = if (hasNotifAccess) semantic.safe else semantic.warn,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (hasNotifAccess) "Akses Notifikasi Terhubung" else "Izin Akses Notifikasi Diperlukan",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = if (hasNotifAccess) "Lynx tidak membaca teks atau pengirim pesan; hanya memicu animasi bezel."
                            else "Ketuk untuk mengaktifkan Listener Notifikasi di Setelan Android.",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 15.sp
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = com.noir.lynx.core.locale.localizedUiText("Buka Setelan"),
                    tint = colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AutoSkipHeroCard(
    prefs: HudPreferences,
    onToggle: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val accent = colorScheme.primary
    val enabled = prefs.autoSkipEnabled

    val infiniteTransition = rememberInfiniteTransition(label = "autoskip_dot")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "autoskip_dot_alpha"
    )

    val totalTargets = GenshinSkipEngine.SUPPORTED_PACKAGES.size + prefs.autoSkipCustomPackages.size
    val choiceLabel = when {
        prefs.autoSkipChoiceBottom || prefs.autoSkipChoiceRank == 0 -> "Opsi Bawah"
        prefs.autoSkipChoiceRank in 2..5 -> "Opsi #${prefs.autoSkipChoiceRank}"
        else -> "Opsi Atas"
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (enabled) accent.copy(alpha = 0.5f) else colorScheme.outlineVariant.copy(alpha = 0.7f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (enabled) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.FastForward,
                            contentDescription = com.noir.lynx.core.locale.localizedUiText("Auto-Skip Dialog"),
                            tint = if (enabled) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Auto-Skip Genshin & Dialog",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (enabled) semantic.safe.copy(alpha = dotAlpha)
                                        else colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                    )
                            )
                            Text(
                                text = if (enabled) "Aktif • Pil siap di game target" else "Nonaktif • Ketuk sakelar untuk aktifkan",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (enabled) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Switch(
                    checked = enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = accent,
                        checkedThumbColor = colorScheme.onPrimary,
                        uncheckedTrackColor = colorScheme.surfaceContainerHighest,
                        uncheckedThumbColor = colorScheme.onSurfaceVariant,
                        uncheckedBorderColor = colorScheme.outline
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AddonMetaChip(Icons.Default.Speed, "${prefs.autoSkipSpeedMs} ms", Modifier.weight(1f))
                AddonMetaChip(Icons.Default.TouchApp, choiceLabel, Modifier.weight(1.1f))
                AddonMetaChip(Icons.Default.SportsEsports, "$totalTargets Game", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AddonMetaChip(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.6.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AutoSkipTuningCard(
    prefs: HudPreferences,
    store: HudPreferencesStore
) {
    val colorScheme = MaterialTheme.colorScheme
    val accent = colorScheme.primary

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Kecepatan & Presisi Ketukan",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface
                )
                Surface(shape = CircleShape, color = colorScheme.primaryContainer) {
                    Text(
                        text = "${prefs.autoSkipSpeedMs} ms",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    70L to "Cepat\n70 ms",
                    200L to "Normal\n200 ms",
                    380L to "Santai\n380 ms"
                ).forEach { (ms, label) ->
                    val selected = prefs.autoSkipSpeedMs == ms
                    Surface(
                        onClick = { store.setAutoSkipSpeed(ms) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            if (selected) 1.dp else 0.7.dp,
                            if (selected) accent else colorScheme.outlineVariant.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                lineHeight = 14.sp
                            )
                        }
                    }
                }
            }

            LynxSlider(
                label = "Interval Ketukan Kustom",
                value = prefs.autoSkipSpeedMs.toFloat(),
                onValueChange = { store.setAutoSkipSpeed((it / 5f).roundToInt() * 5L) },
                valueRange = 45f..600f,
                displayValue = "${prefs.autoSkipSpeedMs} ms",
                formatDisplay = { "${it.roundToInt()} ms" },
                accentColor = accent
            )

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Prioritas Peringkat Pilihan Dialog (1–5+ Opsi)",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface
                )
                Text(
                    text = "Vision menghitung jumlah opsi kanan secara tepat dari atas ke bawah. Jika dialog punya opsi lebih sedikit, otomatis memilih opsi paling mendekati.",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 14.5.sp
                )
                val rankRows = listOf(
                    listOf(1 to "#1 Atas", 2 to "#2 Opsi", 3 to "#3 Opsi"),
                    listOf(4 to "#4 Opsi", 5 to "#5 Opsi", 0 to "Bawah")
                )
                rankRows.forEach { pairRow ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pairRow.forEach { (rk, label) ->
                            val selected = prefs.autoSkipChoiceRank == rk
                            Surface(
                                onClick = { store.setAutoSkipChoiceRank(rk) },
                                shape = CircleShape,
                                color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    if (selected) 1.dp else 0.7.dp,
                                    if (selected) accent else colorScheme.outlineVariant.copy(alpha = 0.6f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                    Text(
                                        text = label,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)

            AddonSwitchRow(
                title = "Auto Pick-Up Barang & Drop (Turunan)",
                subtitle = "Ambil item/drop di Open World secara otomatis. Mengabaikan ikon NPC, Craft, & Patung.",
                checked = prefs.autoPickupEnabled,
                onCheckedChange = store::setAutoPickupEnabled
            )
            if (prefs.autoPickupEnabled) {
                AddonSwitchRow(
                    title = "Ambil Semua Sekaligus (≥2 Item)",
                    subtitle = "Tap area Collect-All saat tumpukan barang murni terdeteksi (aman tanpa NPC).",
                    checked = prefs.autoPickupCollectAll,
                    onCheckedChange = store::setAutoPickupCollectAll
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Batas Waktu Mode Manual Nonstop",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(30 to "30 dtk", 60 to "60 dtk", 120 to "120 dtk").forEach { (sec, label) ->
                        val selected = prefs.autoSkipManualTimeoutSec == sec
                        Surface(
                            onClick = { store.setAutoSkipManualTimeoutSec(sec) },
                            shape = CircleShape,
                            color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                if (selected) 1.dp else 0.7.dp,
                                if (selected) accent else colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            AddonSwitchRow(
                title = "Skip Narasi Layar Hitam",
                subtitle = "Lewati layar cerita latar hitam & \"Ketuk untuk lanjutkan\"",
                checked = prefs.autoSkipNarration,
                onCheckedChange = store::setAutoSkipNarration
            )
            AddonSwitchRow(
                title = "Umpan Balik Getar Pil",
                subtitle = "Berikan getaran halus saat mengganti mode di pil mengambang",
                checked = prefs.autoSkipHaptic,
                onCheckedChange = store::setAutoSkipHaptic
            )
        }
    }
}

@Composable
private fun AddonSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 14.5.sp
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }
    }
}

@Composable
private fun AutoSkipGamesCard(
    customPackages: Set<String>,
    context: Context,
    onOpenPicker: () -> Unit,
    onRemovePackage: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val builtInList = remember { GenshinSkipEngine.SUPPORTED_PACKAGE_LABELS.entries.toList() }
    val installedLabels = remember(context, customPackages) {
        val pm = context.packageManager
        customPackages.associateWith { pkg ->
            runCatching {
                pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString()
            }.getOrDefault(pkg)
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Daftar Game Target",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = "Pil Auto-Skip hanya muncul saat game di bawah dibuka",
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant
                    )
                }

                FilledTonalButton(
                    onClick = onOpenPicker,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Tambah", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            for (i in builtInList.indices step 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val first = builtInList[i]
                    BuiltInGameChip(name = first.value, modifier = Modifier.weight(1f))
                    if (i + 1 < builtInList.size) {
                        BuiltInGameChip(name = builtInList[i + 1].value, modifier = Modifier.weight(1f))
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }

            if (customPackages.isNotEmpty()) {
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)
                Text(
                    text = "Game Kustom (${customPackages.size})",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.primary
                )
                customPackages.sorted().forEach { pkg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = installedLabels[pkg] ?: pkg,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = pkg,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onRemovePackage(pkg) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = com.noir.lynx.core.locale.localizedUiText("Hapus game"),
                                    tint = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BuiltInGameChip(
    name: String,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.6.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = name,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AutoSkipPillLayoutCard(
    hasCustomPosition: Boolean,
    onResetPosition: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Pil Pemicu In-Game",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurface
            )
            Text(
                text = "Ketuk pil mengambang di game untuk berganti siklus: AUTO (Deteksi Dialog 2D) → SIAGA → MANUAL (Ketukan Nonstop). Geser pil untuk memindahkan posisinya.",
                fontSize = 11.5.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 16.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (hasCustomPosition) "Posisi kustom tersimpan" else "Memakai posisi bawaan tepi kanan",
                    fontSize = 11.5.sp,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = onResetPosition,
                    enabled = hasCustomPosition,
                    shape = CircleShape,
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset Posisi", fontSize = 11.5.sp)
                }
            }
        }
    }
}

@Composable
private fun AddCustomAutoSkipGameDialog(
    context: Context,
    existingCustom: Set<String>,
    onAdd: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val catalog = remember(context) { HudAppCatalog(context) }
    val apps by catalog.apps.collectAsState(initial = emptyList())
    var query by remember { mutableStateOf("") }

    val availableApps = remember(apps, existingCustom, query) {
        val q = query.trim().lowercase()
        apps.filter { app ->
            !GenshinSkipEngine.isGameSupported(app.packageName, existingCustom) &&
                (q.isEmpty() || app.label.lowercase().contains(q) || app.packageName.lowercase().contains(q))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Tambah Game Auto-Skip",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LynxSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Cari game atau nama package...",
                    accentColor = colorScheme.primary
                )

                if (apps.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                    }
                } else if (availableApps.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(100.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Tidak ada aplikasi yang cocok",
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(availableApps, key = { it.packageName }) { app ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onAdd(app.packageName) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Image(
                                        bitmap = app.icon.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier.size(28.dp).clip(RoundedCornerShape(7.dp))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.label,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = app.packageName,
                                            fontSize = 10.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.AddCircleOutline,
                                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Pilih"),
                                        tint = colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        }
    )
}
