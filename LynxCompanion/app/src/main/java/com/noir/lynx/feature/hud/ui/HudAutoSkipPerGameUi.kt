package com.noir.lynx.feature.hud.ui

import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.controls.LynxSlider
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.hud.autoskip.GameSkipBuiltInDef
import com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry
import com.noir.lynx.feature.hud.autoskip.GameSkipProfileType
import com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine
import com.noir.lynx.feature.hud.data.HudAppCatalog
import com.noir.lynx.feature.hud.data.HudPerGameConfig
import com.noir.lynx.feature.hud.data.HudPerGameConfigStore
import com.noir.lynx.feature.hud.data.HudPreferences
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.roundToInt

private data class AutoSkipInfoTopic(
    val title: String,
    val tag: String,
    val body: String,
    val tip: String
)

private val AUTO_SKIP_INFO_TOPICS: Map<String, AutoSkipInfoTopic> = mapOf(
    "hub_summary" to AutoSkipInfoTopic(
        title = "Ringkasan Profil",
        tag = "Daftar Game",
        body = "Semua game tetap berada di dalam satu menu Auto-Skip Dialog Game supaya katalog Ekstensi Game tidak penuh. Meski satu pintu, pengaturan tiap game disimpan terpisah dan tidak saling memengaruhi.",
        tip = "Vision 2D membaca elemen dialog di layar secara otomatis, sedangkan Manual mengetuk titik yang ditentukan sendiri tanpa pembacaan layar."
    ),
    "hub_installed" to AutoSkipInfoTopic(
        title = "Terpasang di Perangkat",
        tag = "Prioritas Utama",
        body = "Game yang terdeteksi terpasang di ponsel ditampilkan paling atas agar cepat diatur. Gunakan tombol Tambah untuk memasukkan game RPG, gacha, atau visual novel lain sebagai profil Manual Kustom.",
        tip = "Sakelar di sebelah kanan mengaktifkan atau mematikan profil game tersebut saja tanpa memengaruhi game lain."
    ),
    "hub_presets" to AutoSkipInfoTopic(
        title = "Profil Siap Pakai",
        tag = "Belum Terpasang",
        body = "Daftar profil bawaan untuk game yang saat ini belum terpasang di ponsel. Profil boleh diatur lebih dulu dan akan langsung siap dipakai begitu gamenya dipasang nanti.",
        tip = "HSR, ZZZ, WuWa, dan HI3 memakai profil Manual Kustom sampai ada kalibrasi deteksi 2D dari tangkapan layar asli."
    ),
    "hub_pill" to AutoSkipInfoTopic(
        title = "Pil Pemicu In-Game (Bersama)",
        tag = "Kontrol Saat Bermain",
        body = "Pil mengambang kecil hanya muncul saat game target berada di layar penuh. Ketuk pil untuk berganti mode: Siaga, Otomatis (untuk profil Vision 2D), atau Manual.",
        tip = "Pil bisa digeser bebas saat bermain. Jika terlalu ke pinggir atau tergeser tidak sengaja, tekan Reset Posisi."
    ),
    "genshin_profile" to AutoSkipInfoTopic(
        title = "Profil Vision 2D · Penuh",
        tag = "Khusus Genshin Impact",
        body = "Mendeteksi elemen dialog asli Genshin Impact seperti cakram kontrol kiri atas, nama pembicara emas, layar hitam narasi, dan kolom pilihan dialog kanan.",
        tip = "Tidak mengubah file game sama sekali; bekerja dengan membaca area layar tertentu lalu mengirim ketukan normal."
    ),
    "genshin_speed" to AutoSkipInfoTopic(
        title = "Kecepatan & Presisi",
        tag = "Interval & Pilihan Dialog",
        body = "Interval (ms) mengatur jeda antar ketukan saat dialog aktif. Nilai kecil mempercepat skip tetapi lebih rapat; nilai lebih besar memberi ruang bagi animasi transisi teks dan suara.",
        tip = "Prioritas Pilihan (#1–#5 / Bawah) menentukan opsi mana yang otomatis dipilih saat dialog bercabang. Jika jumlah opsi lebih sedikit, sistem memilih opsi terdekat."
    ),
    "genshin_pickup" to AutoSkipInfoTopic(
        title = "Auto Pick-Up Barang",
        tag = "Khusus Genshin Impact",
        body = "Otomatis mengetuk item dan drop saat eksplorasi Open World dengan filter yang membedakan ikon barang dari ikon NPC, Meja Craft, dan Patung.",
        tip = "Aktifkan Berhenti saat jari menyentuh agar tidak mengganggu joystick, serta Ambil semua sekaligus saat ada 2 atau lebih tumpukan barang."
    ),
    "genshin_safety" to AutoSkipInfoTopic(
        title = "Opsi Dialog & Pengaman",
        tag = "Narasi & Batas Waktu",
        body = "Skip Narasi Layar Hitam otomatis melewati layar cerita bertuliskan Ketuk untuk lanjutkan. Batas Waktu Mode Manual Nonstop menghentikan ketukan terus-menerus secara otomatis agar aman bila lupa dijeda.",
        tip = "Gunakan 30 atau 60 detik bila sering memakai mode Manual di cutscene panjang."
    ),
    "manual_status" to AutoSkipInfoTopic(
        title = "Profil Deteksi 2D Belum Tersedia",
        tag = "Status Jujur",
        body = "Tampilan UI, posisi tombol Skip, dan warna dialog game ini berbeda dari Genshin Impact sehingga deteksi 2D Genshin tidak akurat dipakai di sini.",
        tip = "Mode Manual Kustom jauh lebih ringan karena tidak menjalankan screencap berulang, sehingga CPU dan baterai tetap hemat. Auto Pick-Up khusus Genshin disembunyikan agar tidak membingungkan."
    ),
    "manual_pins" to AutoSkipInfoTopic(
        title = "Posisi Titik Ketuk (Lanskap)",
        tag = "Koordinat Persentase",
        body = "Geser Pin 1 ke lokasi tombol Skip atau area lanjut dialog pada layar lanskap. Posisi disimpan dalam persentase layar agar tetap akurat di berbagai resolusi dan rasio layar.",
        tip = "Matikan 2 Titik bila game cukup menekan satu tombol Skip saja. Aktifkan 2 Titik bila setelah Skip masih perlu menekan konfirmasi atau lanjut di area bawah."
    ),
    "manual_safety" to AutoSkipInfoTopic(
        title = "Interval & Pengaman",
        tag = "Mode Manual Kustom",
        body = "Mengatur jeda antar ketukan (60–1000 ms), jeda otomatis saat jari sedang menyentuh kontrol game, dan batas waktu berhenti otomatis untuk mode nonstop.",
        tip = "Untuk dialog dengan animasi fade-in, interval 220–400 ms biasanya paling stabil dan tidak melewatkan tombol."
    ),
    "manual_sample" to AutoSkipInfoTopic(
        title = "Bantu Kalibrasi Deteksi 2D",
        tag = "Simpanan Lokal",
        body = "Menyimpan satu tangkapan layar beserta info resolusi secara lokal di folder /sdcard/Lynx/scenes/<game>/ untuk bahan pembuatan profil deteksi 2D khusus game ini di pembaruan mendatang.",
        tip = "File hanya tersimpan di penyimpanan internal ponsel dan tidak dikirim ke mana pun secara otomatis."
    )
)

private data class AutoSkipGameEntry(
    val id: String,
    val displayName: String,
    val packages: List<String>,
    val primaryPackage: String,
    val profileType: GameSkipProfileType,
    val installed: Boolean,
    val isCustom: Boolean,
    val builtInDef: GameSkipBuiltInDef?
)

private fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean = runCatching {
    pm.getApplicationInfo(pkg, 0)
    true
}.getOrDefault(false)

private fun resolveAppLabel(pm: PackageManager, pkg: String): String = runCatching {
    pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString()
}.getOrDefault(pkg)

private fun buildGameEntries(
    context: Context,
    customPackages: Set<String>
): List<AutoSkipGameEntry> {
    val pm = context.packageManager
    val builtIns = GameSkipProfileRegistry.BUILT_IN_PROFILES.map { def ->
        val installedPkg = def.packages.firstOrNull { isPackageInstalled(pm, it) }
        AutoSkipGameEntry(
            id = def.id,
            displayName = def.displayName,
            packages = def.packages,
            primaryPackage = installedPkg ?: def.primaryPackage,
            profileType = def.profileType,
            installed = installedPkg != null,
            isCustom = false,
            builtInDef = def
        )
    }
    val builtInPkgSet = GameSkipProfileRegistry.BUILT_IN_PROFILES
        .flatMap { it.packages }
        .map { it.lowercase() }
        .toSet()
    val customs = customPackages
        .map { it.trim() }
        .filter { it.isNotBlank() && it.lowercase() !in builtInPkgSet }
        .distinctBy { it.lowercase() }
        .sorted()
        .map { pkg ->
            val type = GameSkipProfileRegistry.resolveProfileType(pkg)
            AutoSkipGameEntry(
                id = "custom:${pkg.lowercase()}",
                displayName = resolveAppLabel(pm, pkg),
                packages = listOf(pkg),
                primaryPackage = pkg,
                profileType = type,
                installed = isPackageInstalled(pm, pkg),
                isCustom = true,
                builtInDef = null
            )
        }
    return builtIns + customs
}

private fun loadEffectiveGameConfig(
    entry: AutoSkipGameEntry,
    perGameStore: HudPerGameConfigStore,
    prefs: HudPreferences
): HudPerGameConfig {
    val synced = GameSkipProfileRegistry.readSyncedProfileJson(prefs.autoSkipProfilesJson, entry.primaryPackage)
    return if (synced != null) {
        HudPerGameConfig.fromJson(entry.primaryPackage, synced)
    } else if (perGameStore.hasCustomConfig(entry.primaryPackage)) {
        perGameStore.load(entry.primaryPackage)
    } else {
        HudPerGameConfig(packageName = entry.primaryPackage)
    }
}

private fun saveGameConfig(
    entry: AutoSkipGameEntry,
    perGameStore: HudPerGameConfigStore,
    store: HudPreferencesStore,
    transform: (HudPerGameConfig) -> HudPerGameConfig
): HudPerGameConfig {
    var lastSaved = HudPerGameConfig(packageName = entry.primaryPackage)
    entry.packages.forEach { pkg ->
        val updated = perGameStore.update(pkg, transform) ?: transform(perGameStore.load(pkg)).copy(packageName = pkg)
        store.setAutoSkipProfileSync(pkg, updated.toAutoSkipSyncJson())
        if (pkg.equals(entry.primaryPackage, ignoreCase = true)) {
            lastSaved = updated
        }
    }
    return lastSaved
}

/**
 * Per-game Auto-Skip hub & dedicated profile editors matching the approved 1:1 HTML design.
 * Keeps one clean catalog door while isolating Vision 2D (Genshin) from Manual Custom tap-pin profiles.
 */
@Composable
internal fun AutoSkipPerGameScreen(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context,
    hasCustomPillPos: Boolean,
    onResetPillPos: () -> Unit
) {
    val perGameStore = remember(context) { HudPerGameConfigStore(context) }
    var configVersion by remember { mutableIntStateOf(0) }
    var selectedGameId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddGameDialog by remember { mutableStateOf(false) }
    var activeInfoKey by remember { mutableStateOf<String?>(null) }
    var confirmRemoveEntry by remember { mutableStateOf<AutoSkipGameEntry?>(null) }

    val entries = remember(context, prefs.autoSkipCustomPackages) {
        buildGameEntries(context, prefs.autoSkipCustomPackages)
    }
    val selectedEntry = remember(entries, selectedGameId) {
        entries.firstOrNull { it.id == selectedGameId }
    }

    BackHandler(enabled = selectedEntry != null) {
        selectedGameId = null
    }

    AnimatedContent(
        targetState = selectedEntry,
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally(animationSpec = tween(220)) { it / 4 } + fadeIn(animationSpec = tween(180)))
                    .togetherWith(slideOutHorizontally(animationSpec = tween(180)) { -it / 4 } + fadeOut(animationSpec = tween(140)))
            } else {
                (slideInHorizontally(animationSpec = tween(220)) { -it / 4 } + fadeIn(animationSpec = tween(180)))
                    .togetherWith(slideOutHorizontally(animationSpec = tween(180)) { it / 4 } + fadeOut(animationSpec = tween(140)))
            }
        },
        label = "AutoSkipPerGameTransition"
    ) { activeEntry ->
        if (activeEntry == null) {
            AutoSkipPerGameHub(
                entries = entries,
                prefs = prefs,
                perGameStore = perGameStore,
                configVersion = configVersion,
                hasCustomPillPos = hasCustomPillPos,
                onMasterToggle = store::setAutoSkipEnabled,
                onToggleGame = { entry, next ->
                    saveGameConfig(entry, perGameStore, store) { it.copy(autoSkipEnabled = next) }
                    configVersion += 1
                    if (next && !prefs.autoSkipEnabled) {
                        store.setAutoSkipEnabled(true)
                    }
                },
                onOpenGame = { selectedGameId = it.id },
                onOpenAddDialog = { showAddGameDialog = true },
                onToggleHaptic = store::setAutoSkipHaptic,
                onResetPillPos = onResetPillPos,
                onOpenInfo = { activeInfoKey = it }
            )
        } else {
            val currentCfg = remember(activeEntry, configVersion, prefs.autoSkipProfilesJson) {
                loadEffectiveGameConfig(activeEntry, perGameStore, prefs)
            }
            val enabledForGame = currentCfg.autoSkipEnabled ?: GameSkipProfileRegistry.defaultEnabledWhenUnset(
                activeEntry.primaryPackage,
                prefs.autoSkipCustomPackages
            )
            if (activeEntry.profileType == GameSkipProfileType.VISION_GENSHIN) {
                GenshinProfileDetail(
                    entry = activeEntry,
                    cfg = currentCfg,
                    globalPrefs = prefs,
                    enabledForGame = enabledForGame,
                    onBack = { selectedGameId = null },
                    onUpdate = { transform ->
                        saveGameConfig(activeEntry, perGameStore, store, transform)
                        configVersion += 1
                    },
                    onSyncGlobalPickup = { transform ->
                        transform(store)
                    },
                    onOpenInfo = { activeInfoKey = it }
                )
            } else {
                ManualCustomProfileDetail(
                    entry = activeEntry,
                    cfg = currentCfg,
                    globalPrefs = prefs,
                    context = context,
                    enabledForGame = enabledForGame,
                    onBack = { selectedGameId = null },
                    onUpdate = { transform ->
                        saveGameConfig(activeEntry, perGameStore, store, transform)
                        configVersion += 1
                    },
                    onRequestRemove = if (activeEntry.isCustom) {
                        { confirmRemoveEntry = activeEntry }
                    } else null,
                    onOpenInfo = { activeInfoKey = it }
                )
            }
        }
    }

    if (showAddGameDialog) {
        AddCustomAutoSkipGameDialog(
            context = context,
            existingCustom = prefs.autoSkipCustomPackages,
            onAdd = { pkg ->
                store.setAutoSkipCustomPackages(prefs.autoSkipCustomPackages + pkg)
                val updated = perGameStore.update(pkg) { it.copy(autoSkipEnabled = true) }
                    ?: HudPerGameConfig(packageName = pkg, autoSkipEnabled = true)
                store.setAutoSkipProfileSync(pkg, updated.toAutoSkipSyncJson())
                configVersion += 1
                showAddGameDialog = false
                selectedGameId = "custom:${pkg.lowercase()}"
            },
            onDismiss = { showAddGameDialog = false }
        )
    }

    activeInfoKey?.let { key ->
        AUTO_SKIP_INFO_TOPICS[key]?.let { topic ->
            AutoSkipInfoDialog(
                topic = topic,
                onDismiss = { activeInfoKey = null }
            )
        }
    }

    confirmRemoveEntry?.let { victim ->
        AlertDialog(
            onDismissRequest = { confirmRemoveEntry = null },
            title = { Text("Hapus Game Kustom", fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Hapus ${victim.displayName} (${victim.primaryPackage}) dari daftar Auto-Skip Dialog Game?",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    store.setAutoSkipCustomPackages(prefs.autoSkipCustomPackages - victim.primaryPackage)
                    store.setAutoSkipProfileSync(victim.primaryPackage, null)
                    perGameStore.update(victim.primaryPackage) {
                        it.copy(
                            autoSkipEnabled = null,
                            autoSkipUseTwoPins = null,
                            autoSkipPin1X = null,
                            autoSkipPin1Y = null,
                            autoSkipPin2X = null,
                            autoSkipPin2Y = null
                        )
                    }
                    configVersion += 1
                    selectedGameId = null
                    confirmRemoveEntry = null
                }) {
                    Text("Hapus", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoveEntry = null }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun AutoSkipPerGameHub(
    entries: List<AutoSkipGameEntry>,
    prefs: HudPreferences,
    perGameStore: HudPerGameConfigStore,
    configVersion: Int,
    hasCustomPillPos: Boolean,
    onMasterToggle: (Boolean) -> Unit,
    onToggleGame: (AutoSkipGameEntry, Boolean) -> Unit,
    onOpenGame: (AutoSkipGameEntry) -> Unit,
    onOpenAddDialog: () -> Unit,
    onToggleHaptic: (Boolean) -> Unit,
    onResetPillPos: () -> Unit,
    onOpenInfo: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current

    val installedEntries = remember(entries) { entries.filter { it.installed || it.isCustom } }
    val presetEntries = remember(entries) { entries.filter { !it.installed && !it.isCustom } }
    val visionCount = remember(entries) { entries.count { it.profileType == GameSkipProfileType.VISION_GENSHIN } }
    val manualCount = entries.size - visionCount
    val activeCount = remember(entries, configVersion, prefs.autoSkipProfilesJson, prefs.autoSkipCustomPackages) {
        entries.count { entry ->
            val cfg = loadEffectiveGameConfig(entry, perGameStore, prefs)
            cfg.autoSkipEnabled ?: GameSkipProfileRegistry.defaultEnabledWhenUnset(
                entry.primaryPackage,
                prefs.autoSkipCustomPackages
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Summary & master switch card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(
                1.dp,
                if (prefs.autoSkipEnabled) colorScheme.primary.copy(alpha = 0.45f)
                else colorScheme.outlineVariant.copy(alpha = 0.7f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (prefs.autoSkipEnabled) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FastForward,
                            contentDescription = null,
                            tint = if (prefs.autoSkipEnabled) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Ringkasan Profil",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            AutoSkipInfoIconButton("hub_summary", "Ringkasan Profil", onOpenInfo)
                        }
                        Text(
                            text = if (prefs.autoSkipEnabled) {
                                "Aktif · ketuk game untuk mengatur aturan & titik ketuk"
                            } else {
                                "Nonaktif · nyalakan untuk mengaktifkan pil in-game"
                            },
                            fontSize = 11.2.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 14.5.sp
                        )
                    }
                    Switch(
                        checked = prefs.autoSkipEnabled,
                        onCheckedChange = onMasterToggle,
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPillChip(
                        label = "$visionCount Vision 2D",
                        bg = semantic.safeContainer.copy(alpha = 0.6f),
                        fg = semantic.onSafeContainer,
                        border = semantic.safe.copy(alpha = 0.4f),
                        modifier = Modifier.weight(1f)
                    )
                    StatusPillChip(
                        label = "$manualCount Manual",
                        bg = semantic.warnContainer.copy(alpha = 0.6f),
                        fg = semantic.onWarnContainer,
                        border = semantic.warn.copy(alpha = 0.4f),
                        modifier = Modifier.weight(1f)
                    )
                    StatusPillChip(
                        label = "$activeCount Aktif",
                        bg = colorScheme.surfaceContainerHigh,
                        fg = colorScheme.onSurface,
                        border = colorScheme.outlineVariant.copy(alpha = 0.6f),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Installed & custom games section
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Terpasang di Perangkat (${installedEntries.size})",
                        fontSize = 12.2.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    AutoSkipInfoIconButton("hub_installed", "Terpasang di Perangkat", onOpenInfo)
                }
                FilledTonalButton(
                    onClick = onOpenAddDialog,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Tambah", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            if (installedEntries.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.surfaceContainer,
                    border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Belum ada profil game bawaan yang terdeteksi terpasang. Ketuk Tambah untuk memilih game lain sebagai profil Manual Kustom.",
                        fontSize = 11.5.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                installedEntries.forEach { entry ->
                    val cfg = remember(entry, configVersion, prefs.autoSkipProfilesJson) {
                        loadEffectiveGameConfig(entry, perGameStore, prefs)
                    }
                    val enabled = cfg.autoSkipEnabled ?: GameSkipProfileRegistry.defaultEnabledWhenUnset(
                        entry.primaryPackage,
                        prefs.autoSkipCustomPackages
                    )
                    AutoSkipGameRowCard(
                        entry = entry,
                        cfg = cfg,
                        prefs = prefs,
                        masterOn = prefs.autoSkipEnabled,
                        gameEnabled = enabled,
                        onToggle = { onToggleGame(entry, it) },
                        onOpen = { onOpenGame(entry) }
                    )
                }
            }
        }

        // Ready-to-use uninstalled built-in profiles
        if (presetEntries.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 2.dp)
                ) {
                    Text(
                        text = "Profil Siap Pakai (${presetEntries.size})",
                        fontSize = 12.2.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceVariant
                    )
                    AutoSkipInfoIconButton("hub_presets", "Profil Siap Pakai", onOpenInfo)
                }

                presetEntries.forEach { entry ->
                    val cfg = remember(entry, configVersion, prefs.autoSkipProfilesJson) {
                        loadEffectiveGameConfig(entry, perGameStore, prefs)
                    }
                    val enabled = cfg.autoSkipEnabled ?: GameSkipProfileRegistry.defaultEnabledWhenUnset(
                        entry.primaryPackage,
                        prefs.autoSkipCustomPackages
                    )
                    AutoSkipGameRowCard(
                        entry = entry,
                        cfg = cfg,
                        prefs = prefs,
                        masterOn = prefs.autoSkipEnabled,
                        gameEnabled = enabled,
                        onToggle = { onToggleGame(entry, it) },
                        onOpen = { onOpenGame(entry) }
                    )
                }
            }
        }

        // Shared in-game trigger pill card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Pil Pemicu In-Game (Bersama)",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    AutoSkipInfoIconButton("hub_pill", "Pil Pemicu In-Game", onOpenInfo)
                }
                Text(
                    text = "Berlaku untuk semua game aktif. Ketuk pil saat bermain untuk berganti mode: Siaga, Otomatis (profil Vision 2D), atau Manual.",
                    fontSize = 11.2.sp,
                    color = colorScheme.onSurfaceVariant,
                    lineHeight = 15.5.sp
                )
                AutoSkipSwitchRow(
                    title = "Getar Saat Ganti Mode",
                    subtitle = "Berikan umpan balik halus saat mengetuk pil mengambang",
                    checked = prefs.autoSkipHaptic,
                    onCheckedChange = onToggleHaptic
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (hasCustomPillPos) "Posisi kustom tersimpan" else "Posisi bawaan tepi kanan",
                        fontSize = 11.5.sp,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = onResetPillPos,
                        enabled = hasCustomPillPos,
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset Posisi", fontSize = 11.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoSkipGameRowCard(
    entry: AutoSkipGameEntry,
    cfg: HudPerGameConfig,
    prefs: HudPreferences,
    masterOn: Boolean,
    gameEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val isGenshin = entry.profileType == GameSkipProfileType.VISION_GENSHIN
    val highlighted = masterOn && gameEnabled
    val speedMs = cfg.autoSkipSpeedMs ?: if (isGenshin) prefs.autoSkipSpeedMs else (entry.builtInDef?.defaultSpeedMs ?: 220L)
    val twoPins = cfg.autoSkipUseTwoPins ?: (entry.builtInDef?.defaultTwoPins ?: true)
    val extraMeta = if (isGenshin) {
        val pickOn = cfg.autoPickupEnabled ?: prefs.autoPickupEnabled
        if (pickOn) "Auto Pick-Up aktif" else "Vision 2D"
    } else {
        "${if (twoPins) "2 titik" else "1 titik"} · $speedMs ms"
    }
    val initials = remember(entry.displayName) {
        entry.displayName.trim().take(2).uppercase()
    }

    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(
            if (highlighted) 1.dp else 0.75.dp,
            if (highlighted) colorScheme.primary.copy(alpha = 0.45f)
            else colorScheme.outlineVariant.copy(alpha = 0.65f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isGenshin) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initials,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isGenshin) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = entry.displayName,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isGenshin) semantic.safeContainer else semantic.warnContainer
                    ) {
                        Text(
                            text = if (isGenshin) "Penuh · Vision 2D" else "Manual Kustom",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isGenshin) semantic.onSafeContainer else semantic.onWarnContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            maxLines = 1
                        )
                    }
                    Text(
                        text = extraMeta,
                        fontSize = 10.2.sp,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Switch(
                checked = gameEnabled,
                onCheckedChange = onToggle,
                modifier = Modifier.heightIn(min = 48.dp)
            )

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Buka pengaturan ${entry.displayName}",
                tint = colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun GenshinProfileDetail(
    entry: AutoSkipGameEntry,
    cfg: HudPerGameConfig,
    globalPrefs: HudPreferences,
    enabledForGame: Boolean,
    onBack: () -> Unit,
    onUpdate: ((HudPerGameConfig) -> HudPerGameConfig) -> Unit,
    onSyncGlobalPickup: ((HudPreferencesStore) -> Unit) -> Unit,
    onOpenInfo: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val speedMs = (cfg.autoSkipSpeedMs ?: globalPrefs.autoSkipSpeedMs).coerceIn(45L, 600L)
    val choiceRank = cfg.autoSkipChoiceRank ?: globalPrefs.autoSkipChoiceRank
    val narrationOn = cfg.autoSkipNarration ?: globalPrefs.autoSkipNarration
    val manualTimeoutSec = cfg.autoSkipManualTimeoutSec ?: globalPrefs.autoSkipManualTimeoutSec
    val pickupEnabled = cfg.autoPickupEnabled ?: globalPrefs.autoPickupEnabled
    val pickupCollectAll = cfg.autoPickupCollectAll ?: globalPrefs.autoPickupCollectAll
    val pickupTouchYield = cfg.autoPickupTouchYield ?: globalPrefs.autoPickupTouchYield
    val pickupPauseWithOverlay = cfg.autoPickupPauseWithOverlay ?: globalPrefs.autoPickupPauseWithOverlay

    val choiceLabel = when {
        choiceRank == 0 -> "Bawah"
        choiceRank in 2..5 -> "Opsi #$choiceRank"
        else -> "Opsi #1"
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ProfileDetailBackHeader(
            title = entry.displayName,
            subtitle = "Profil Vision 2D · Penuh (Global & CN)",
            enabled = enabledForGame,
            onBack = onBack,
            onToggleEnabled = { next -> onUpdate { it.copy(autoSkipEnabled = next) } }
        )

        // Vision 2D badge card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.9.dp, semantic.safe.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(shape = CircleShape, color = semantic.safeContainer) {
                                Text(
                                    text = "Penuh · Vision 2D",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = semantic.onSafeContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                            Text("CN & Global", fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = colorScheme.onSurfaceVariant)
                        }
                        Text(
                            text = "Deteksi cakram krem, nama pembicara emas, narasi layar hitam, dan pil pilihan kanan.",
                            fontSize = 11.2.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 15.sp
                        )
                    }
                    AutoSkipInfoIconButton("genshin_profile", "Profil Vision 2D", onOpenInfo)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPillChip("$speedMs ms", colorScheme.surfaceContainerHigh, colorScheme.onSurface, colorScheme.outlineVariant.copy(alpha = 0.6f), Modifier.weight(1f))
                    StatusPillChip(choiceLabel, colorScheme.surfaceContainerHigh, colorScheme.onSurface, colorScheme.outlineVariant.copy(alpha = 0.6f), Modifier.weight(1f))
                    StatusPillChip(if (pickupEnabled) "Pick-Up ON" else "Pick-Up OFF", colorScheme.surfaceContainerHigh, colorScheme.onSurface, colorScheme.outlineVariant.copy(alpha = 0.6f), Modifier.weight(1f))
                }
            }
        }

        // Speed & choice rank
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Kecepatan & Presisi", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                        AutoSkipInfoIconButton("genshin_speed", "Kecepatan & Presisi", onOpenInfo)
                    }
                    Surface(shape = CircleShape, color = colorScheme.primaryContainer) {
                        Text(
                            text = "$speedMs ms",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(70L to "Cepat\n70 ms", 200L to "Normal\n200 ms", 380L to "Santai\n380 ms").forEach { (ms, label) ->
                        val selected = speedMs == ms
                        AutoSkipChoiceChip(
                            label = label,
                            selected = selected,
                            onClick = {
                                onUpdate { it.copy(autoSkipSpeedMs = ms) }
                                onSyncGlobalPickup { it.setAutoSkipSpeed(ms) }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        )
                    }
                }

                LynxSlider(
                    label = "Interval Ketukan Kustom",
                    value = speedMs.toFloat(),
                    onValueChange = { v ->
                        val snapped = ((v / 5f).roundToInt() * 5L).coerceIn(45L, 600L)
                        onUpdate { it.copy(autoSkipSpeedMs = snapped) }
                        onSyncGlobalPickup { it.setAutoSkipSpeed(snapped) }
                    },
                    valueRange = 45f..600f,
                    displayValue = "$speedMs ms",
                    formatDisplay = { "${it.roundToInt()} ms" },
                    accentColor = colorScheme.primary
                )

                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.7.dp)

                Text("Prioritas Pilihan Dialog (1–5+ Opsi)", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                listOf(
                    listOf(1 to "#1 Atas", 2 to "#2 Opsi", 3 to "#3 Opsi"),
                    listOf(4 to "#4 Opsi", 5 to "#5 Opsi", 0 to "Bawah")
                ).forEach { rowItems ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { (rk, label) ->
                            AutoSkipChoiceChip(
                                label = label,
                                selected = choiceRank == rk,
                                shape = CircleShape,
                                onClick = {
                                    onUpdate { it.copy(autoSkipChoiceRank = rk) }
                                    onSyncGlobalPickup { it.setAutoSkipChoiceRank(rk) }
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                            )
                        }
                    }
                }
            }
        }

        // Auto Pick-Up (Genshin exclusive!)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Auto Pick-Up Barang", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                            AutoSkipInfoIconButton("genshin_pickup", "Auto Pick-Up Barang", onOpenInfo)
                            Surface(shape = CircleShape, color = colorScheme.primaryContainer) {
                                Text(
                                    text = "Khusus Genshin",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    maxLines = 1
                                )
                            }
                        }
                        Text(
                            text = "Abaikan ikon NPC, Craft, dan Patung di Open World.",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = pickupEnabled,
                        onCheckedChange = { next ->
                            onUpdate { it.copy(autoPickupEnabled = next) }
                            onSyncGlobalPickup { it.setAutoPickupEnabled(next) }
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }

                if (pickupEnabled) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 0.7.dp)
                    AutoSkipSwitchRow(
                        title = "Ambil Semua Sekaligus (2+ Item)",
                        subtitle = "Ketuk area Collect-All saat tumpukan barang murni terdeteksi.",
                        checked = pickupCollectAll,
                        onCheckedChange = { next ->
                            onUpdate { it.copy(autoPickupCollectAll = next) }
                            onSyncGlobalPickup { it.setAutoPickupCollectAll(next) }
                        }
                    )
                    AutoSkipSwitchRow(
                        title = "Berhenti Saat Jari Menyentuh",
                        subtitle = "Tunda ketukan sementara ketika jari aktif menyentuh layar.",
                        checked = pickupTouchYield,
                        onCheckedChange = { next ->
                            onUpdate { it.copy(autoPickupTouchYield = next) }
                            onSyncGlobalPickup { it.setAutoPickupTouchYield(next) }
                        }
                    )
                    AutoSkipSwitchRow(
                        title = "Jeda Saat Overlay Ditutup",
                        subtitle = "Selaraskan jeda Auto Pick-Up saat jendela overlay disembunyikan.",
                        checked = pickupPauseWithOverlay,
                        onCheckedChange = { next ->
                            onUpdate { it.copy(autoPickupPauseWithOverlay = next) }
                            onSyncGlobalPickup { it.setAutoPickupPauseWithOverlay(next) }
                        }
                    )
                }
            }
        }

        // Narration & timeout
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Opsi Dialog & Pengaman", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                    AutoSkipInfoIconButton("genshin_safety", "Opsi Dialog & Pengaman", onOpenInfo)
                }
                AutoSkipSwitchRow(
                    title = "Skip Narasi Layar Hitam",
                    subtitle = "Lewati layar cerita latar hitam & \"Ketuk untuk lanjutkan\".",
                    checked = narrationOn,
                    onCheckedChange = { next ->
                        onUpdate { it.copy(autoSkipNarration = next) }
                        onSyncGlobalPickup { it.setAutoSkipNarration(next) }
                    }
                )
                Text("Batas Waktu Mode Manual Nonstop", fontSize = 12.2.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30 to "30 dtk", 60 to "60 dtk", 120 to "120 dtk").forEach { (sec, label) ->
                        AutoSkipChoiceChip(
                            label = label,
                            selected = manualTimeoutSec == sec,
                            shape = CircleShape,
                            onClick = {
                                onUpdate { it.copy(autoSkipManualTimeoutSec = sec) }
                                onSyncGlobalPickup { it.setAutoSkipManualTimeoutSec(sec) }
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualCustomProfileDetail(
    entry: AutoSkipGameEntry,
    cfg: HudPerGameConfig,
    globalPrefs: HudPreferences,
    context: Context,
    enabledForGame: Boolean,
    onBack: () -> Unit,
    onUpdate: ((HudPerGameConfig) -> HudPerGameConfig) -> Unit,
    onRequestRemove: (() -> Unit)?,
    onOpenInfo: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val scope = rememberCoroutineScope()
    val def = entry.builtInDef
    val slug = remember(entry.primaryPackage) { GameSkipProfileRegistry.sanitizeSceneSlug(entry.primaryPackage) }

    val speedMs = (cfg.autoSkipSpeedMs ?: def?.defaultSpeedMs ?: 220L).coerceIn(60L, 1000L)
    val manualTimeoutSec = cfg.autoSkipManualTimeoutSec ?: globalPrefs.autoSkipManualTimeoutSec
    val touchYield = cfg.autoSkipTouchYield ?: true
    val twoPins = cfg.autoSkipUseTwoPins ?: def?.defaultTwoPins ?: true
    val savedP1X = cfg.autoSkipPin1X ?: def?.defaultPin1X ?: 0.90f
    val savedP1Y = cfg.autoSkipPin1Y ?: def?.defaultPin1Y ?: 0.13f
    val savedP2X = cfg.autoSkipPin2X ?: def?.defaultPin2X ?: 0.50f
    val savedP2Y = cfg.autoSkipPin2Y ?: def?.defaultPin2Y ?: 0.78f

    var pin1X by remember(entry.id, savedP1X) { mutableFloatStateOf(savedP1X) }
    var pin1Y by remember(entry.id, savedP1Y) { mutableFloatStateOf(savedP1Y) }
    var pin2X by remember(entry.id, savedP2X) { mutableFloatStateOf(savedP2X) }
    var pin2Y by remember(entry.id, savedP2Y) { mutableFloatStateOf(savedP2Y) }
    var savingSample by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ProfileDetailBackHeader(
            title = entry.displayName,
            subtitle = "Manual Kustom · Tanpa Vision 2D",
            enabled = enabledForGame,
            onBack = onBack,
            onToggleEnabled = { next -> onUpdate { it.copy(autoSkipEnabled = next) } }
        )

        // Honest status banner
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = semantic.warnContainer.copy(alpha = 0.25f),
            border = BorderStroke(0.9.dp, semantic.warn.copy(alpha = 0.48f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "Profil deteksi 2D belum tersedia",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = semantic.warn,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        AutoSkipInfoIconButton("manual_status", "Status Profil", onOpenInfo)
                    }
                    Surface(shape = CircleShape, color = semantic.warnContainer) {
                        Text(
                            text = "Manual Kustom",
                            fontSize = 9.8.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = semantic.onWarnContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = "Memakai titik ketuk kustom tanpa screencap sehingga ringan di CPU dan baterai. Opsi Auto Pick-Up khusus Genshin tidak ditampilkan di sini.",
                    fontSize = 11.sp,
                    color = colorScheme.onSurface.copy(alpha = 0.88f),
                    lineHeight = 15.sp
                )
            }
        }

        // Interactive landscape tap-pin editor
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Posisi Titik Ketuk (Lanskap)", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                    AutoSkipInfoIconButton("manual_pins", "Posisi Titik Ketuk", onOpenInfo)
                }
                Text(
                    text = "Geser pin langsung ke tombol Skip atau area lanjut dialog.",
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant
                )

                ManualTapPinStage(
                    pin1X = pin1X,
                    pin1Y = pin1Y,
                    pin2X = pin2X,
                    pin2Y = pin2Y,
                    twoPins = twoPins,
                    onPin1Changed = { x, y ->
                        pin1X = x
                        pin1Y = y
                    },
                    onPin1Commit = { x, y ->
                        onUpdate { it.copy(autoSkipPin1X = x, autoSkipPin1Y = y) }
                    },
                    onPin2Changed = { x, y ->
                        pin2X = x
                        pin2Y = y
                    },
                    onPin2Commit = { x, y ->
                        onUpdate { it.copy(autoSkipPin2X = x, autoSkipPin2Y = y) }
                    }
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(shape = RoundedCornerShape(10.dp), color = colorScheme.surfaceContainerHigh, modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Pin 1", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colorScheme.primary)
                            Text("${(pin1X * 100).roundToInt()}%, ${(pin1Y * 100).roundToInt()}%", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = colorScheme.onSurface)
                        }
                    }
                    Surface(shape = RoundedCornerShape(10.dp), color = colorScheme.surfaceContainerHigh.copy(alpha = if (twoPins) 1f else 0.5f), modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Pin 2", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = semantic.safe)
                            Text(
                                if (twoPins) "${(pin2X * 100).roundToInt()}%, ${(pin2Y * 100).roundToInt()}%" else "Mati",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = colorScheme.onSurface
                            )
                        }
                    }
                }

                AutoSkipSwitchRow(
                    title = "Gunakan 2 Titik Bergantian",
                    subtitle = "Contoh: Pin 1 tombol Skip, Pin 2 tombol konfirmasi atau lanjut.",
                    checked = twoPins,
                    onCheckedChange = { next -> onUpdate { it.copy(autoSkipUseTwoPins = next) } }
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AutoSkipChoiceChip(
                        label = "Skip Kanan",
                        selected = false,
                        onClick = {
                            pin1X = 0.90f; pin1Y = 0.13f; pin2X = 0.50f; pin2Y = 0.78f
                            onUpdate { it.copy(autoSkipPin1X = 0.90f, autoSkipPin1Y = 0.13f, autoSkipPin2X = 0.50f, autoSkipPin2Y = 0.78f) }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                    )
                    AutoSkipChoiceChip(
                        label = "Area Lanjut",
                        selected = false,
                        onClick = {
                            pin1X = 0.50f; pin1Y = 0.78f; pin2X = 0.72f; pin2Y = 0.56f
                            onUpdate { it.copy(autoSkipPin1X = 0.50f, autoSkipPin1Y = 0.78f, autoSkipPin2X = 0.72f, autoSkipPin2Y = 0.56f) }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                    )
                    AutoSkipChoiceChip(
                        label = "Reset Pin",
                        selected = false,
                        onClick = {
                            val rx1 = def?.defaultPin1X ?: 0.90f
                            val ry1 = def?.defaultPin1Y ?: 0.13f
                            val rx2 = def?.defaultPin2X ?: 0.50f
                            val ry2 = def?.defaultPin2Y ?: 0.78f
                            pin1X = rx1; pin1Y = ry1; pin2X = rx2; pin2Y = ry2
                            onUpdate { it.copy(autoSkipPin1X = rx1, autoSkipPin1Y = ry1, autoSkipPin2X = rx2, autoSkipPin2Y = ry2) }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                    )
                }
            }
        }

        // Interval & safety
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Interval & Pengaman", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                        AutoSkipInfoIconButton("manual_safety", "Interval & Pengaman", onOpenInfo)
                    }
                    Surface(shape = CircleShape, color = colorScheme.primaryContainer) {
                        Text(
                            text = "$speedMs ms",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(120L to "Cepat\n120 ms", 220L to "Normal\n220 ms", 400L to "Santai\n400 ms").forEach { (ms, label) ->
                        AutoSkipChoiceChip(
                            label = label,
                            selected = speedMs == ms,
                            onClick = { onUpdate { it.copy(autoSkipSpeedMs = ms) } },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        )
                    }
                }

                LynxSlider(
                    label = "Interval Ketukan",
                    value = speedMs.toFloat(),
                    onValueChange = { v ->
                        val snapped = ((v / 10f).roundToInt() * 10L).coerceIn(60L, 1000L)
                        onUpdate { it.copy(autoSkipSpeedMs = snapped) }
                    },
                    valueRange = 60f..1000f,
                    displayValue = "$speedMs ms",
                    formatDisplay = { "${it.roundToInt()} ms" },
                    accentColor = colorScheme.primary
                )

                AutoSkipSwitchRow(
                    title = "Berhenti Saat Jari Menyentuh",
                    subtitle = "Jeda ketukan otomatis sementara agar tidak mengganggu kontrol.",
                    checked = touchYield,
                    onCheckedChange = { next -> onUpdate { it.copy(autoSkipTouchYield = next) } }
                )

                Text("Batas Waktu Nonstop", fontSize = 12.2.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30 to "30 dtk", 60 to "60 dtk", 120 to "120 dtk").forEach { (sec, label) ->
                        AutoSkipChoiceChip(
                            label = label,
                            selected = manualTimeoutSec == sec,
                            shape = CircleShape,
                            onClick = { onUpdate { it.copy(autoSkipManualTimeoutSec = sec) } },
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                        )
                    }
                }
            }
        }

        // Calibration sample saver
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Bantu Kalibrasi Deteksi 2D", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface)
                        AutoSkipInfoIconButton("manual_sample", "Bantu Kalibrasi", onOpenInfo)
                    }
                    Text(
                        text = "/sdcard/Lynx/scenes/$slug/",
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FilledTonalButton(
                    enabled = !savingSample,
                    onClick = {
                        savingSample = true
                        scope.launch {
                            val res = withContext(Dispatchers.IO) {
                                val dm = context.resources.displayMetrics
                                GenshinSkipEngine.captureSceneSnapshotDetailed(
                                    context = context,
                                    screenWidth = dm.widthPixels,
                                    screenHeight = dm.heightPixels,
                                    packageName = entry.primaryPackage,
                                    mode = "MANUAL_SAMPLE",
                                    matchingPixels = 0,
                                    customSubFolder = slug
                                )
                            }
                            savingSample = false
                            val msg = if (res != null) {
                                "Sampel tersimpan di ${res.directory}"
                            } else {
                                "Gagal menyimpan sampel layar"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    if (savingSample) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(15.dp))
                    }
                    Spacer(Modifier.width(5.dp))
                    Text("Simpan", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (onRequestRemove != null) {
            Surface(
                onClick = onRequestRemove,
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.errorContainer.copy(alpha = 0.35f),
                border = BorderStroke(0.8.dp, colorScheme.error.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = colorScheme.error, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Hapus Game Kustom", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.error)
                }
            }
        }
    }
}

/**
 * Interactive 16:9 landscape pin-tap stage using PointerEventPass.Initial + consume() +
 * requestDisallowInterceptTouchEvent so dragging pins inside LazyColumn never drops or scrolls the page.
 */
@Composable
private fun ManualTapPinStage(
    pin1X: Float,
    pin1Y: Float,
    pin2X: Float,
    pin2Y: Float,
    twoPins: Boolean,
    onPin1Changed: (Float, Float) -> Unit,
    onPin1Commit: (Float, Float) -> Unit,
    onPin2Changed: (Float, Float) -> Unit,
    onPin2Commit: (Float, Float) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val hostView = LocalView.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val latestTwoPins by rememberUpdatedState(twoPins)
    val latestP1X by rememberUpdatedState(pin1X)
    val latestP1Y by rememberUpdatedState(pin1Y)
    val latestP2X by rememberUpdatedState(pin2X)
    val latestP2Y by rememberUpdatedState(pin2Y)
    val latestOnP1 by rememberUpdatedState(onPin1Changed)
    val latestCommitP1 by rememberUpdatedState(onPin1Commit)
    val latestOnP2 by rememberUpdatedState(onPin2Changed)
    val latestCommitP2 by rememberUpdatedState(onPin2Commit)

    var activePin by remember { mutableIntStateOf(0) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF1B2434), Color(0xFF202A3C), Color(0xFF121722))
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var draggingPin = 0
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val pressed = event.changes.firstOrNull { it.pressed }
                        if (pressed != null) {
                            val pos = pressed.position
                            if (draggingPin == 0) {
                                val d1 = hypot(pos.x - latestP1X * w, pos.y - latestP1Y * h)
                                val d2 = if (latestTwoPins) hypot(pos.x - latestP2X * w, pos.y - latestP2Y * h) else Float.MAX_VALUE
                                val hitRadiusPx = with(density) { 42.dp.toPx() }
                                draggingPin = when {
                                    d1 <= hitRadiusPx && d1 <= d2 -> 1
                                    d2 <= hitRadiusPx -> 2
                                    else -> 0
                                }
                                if (draggingPin != 0) {
                                    activePin = draggingPin
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            if (draggingPin != 0) {
                                hostView.parent?.requestDisallowInterceptTouchEvent(true)
                                event.changes.forEach { it.consume() }
                                val nx = GameSkipProfileRegistry.clampPinX(pos.x / w)
                                val ny = GameSkipProfileRegistry.clampPinY(pos.y / h)
                                if (draggingPin == 1) latestOnP1(nx, ny) else latestOnP2(nx, ny)
                            }
                        } else if (draggingPin != 0) {
                            hostView.parent?.requestDisallowInterceptTouchEvent(false)
                            if (draggingPin == 1) latestCommitP1(latestP1X, latestP1Y)
                            else latestCommitP2(latestP2X, latestP2Y)
                            draggingPin = 0
                            activePin = 0
                        }
                    }
                }
            }
    ) {
        val stageWPx = with(density) { maxWidth.toPx() }
        val stageHPx = with(density) { maxHeight.toPx() }
        val pinDp = 36.dp
        val halfPinPx = with(density) { (pinDp / 2).toPx() }

        // Mock "Skip >>" indicator in top-right
        Surface(
            shape = CircleShape,
            color = Color.White.copy(alpha = 0.10f),
            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.28f)),
            modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)
        ) {
            Text(
                text = "Skip >>",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.78f),
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }

        // Mock dialogue box silhouette near bottom
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 10.dp)
                .height(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .border(0.7.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.width(52.dp).height(5.dp).clip(CircleShape).background(Color(0xFFF9BD48).copy(alpha = 0.75f)))
                Box(Modifier.fillMaxWidth(0.74f).height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.42f)))
                Box(Modifier.fillMaxWidth(0.46f).height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.26f)))
            }
        }

        // Pin 1
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        (pin1X * stageWPx - halfPinPx).roundToInt(),
                        (pin1Y * stageHPx - halfPinPx).roundToInt()
                    )
                }
                .size(pinDp)
                .clip(CircleShape)
                .background(colorScheme.primary)
                .border(
                    width = if (activePin == 1) 3.dp else 2.dp,
                    color = if (activePin == 1) Color.White else colorScheme.onPrimary,
                    shape = CircleShape
                )
                .semantics { contentDescription = "Pin ketuk 1" },
            contentAlignment = Alignment.Center
        ) {
            Text("1", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = colorScheme.onPrimary)
        }

        // Pin 2 (optional)
        if (twoPins) {
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (pin2X * stageWPx - halfPinPx).roundToInt(),
                            (pin2Y * stageHPx - halfPinPx).roundToInt()
                        )
                    }
                    .size(pinDp)
                    .clip(CircleShape)
                    .background(semantic.safe)
                    .border(
                        width = if (activePin == 2) 3.dp else 2.dp,
                        color = if (activePin == 2) Color.White else semantic.onSafe,
                        shape = CircleShape
                    )
                    .semantics { contentDescription = "Pin ketuk 2" },
                contentAlignment = Alignment.Center
            ) {
                Text("2", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = semantic.onSafe)
            }
        }
    }
}

@Composable
private fun ProfileDetailBackHeader(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onBack: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Kembali ke daftar game",
                    tint = colorScheme.onSurface
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = onToggleEnabled,
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }
    }
}

@Composable
private fun AutoSkipInfoIconButton(
    topicKey: String,
    label: String,
    onOpenInfo: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable { onOpenInfo(topicKey) }
            .semantics { contentDescription = "Info $label" },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun AutoSkipInfoDialog(
    topic: AutoSkipInfoTopic,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
            }
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(topic.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Surface(shape = CircleShape, color = colorScheme.primaryContainer) {
                    Text(
                        text = topic.tag,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(topic.body, fontSize = 12.8.sp, color = colorScheme.onSurfaceVariant, lineHeight = 18.sp)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.6.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = topic.tip,
                        fontSize = 11.6.sp,
                        color = colorScheme.onSurface,
                        lineHeight = 16.5.sp,
                        modifier = Modifier.padding(11.dp)
                    )
                }
            }
        },
        confirmButton = {
            FilledTonalButton(onClick = onDismiss, shape = CircleShape) {
                Text("Mengerti", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun StatusPillChip(
    label: String,
    bg: Color,
    fg: Color,
    border: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = bg,
        border = BorderStroke(0.7.dp, border),
        modifier = modifier
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(
                text = label,
                fontSize = 10.8.sp,
                fontWeight = FontWeight.SemiBold,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AutoSkipChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(12.dp)
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            if (selected) 1.dp else 0.7.dp,
            if (selected) colorScheme.primary else colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = modifier
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp)) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 14.sp,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun AutoSkipSwitchRow(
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
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontSize = 12.2.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface)
                Text(subtitle, fontSize = 10.8.sp, color = colorScheme.onSurfaceVariant, lineHeight = 14.5.sp)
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
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Tambah Game Kustom", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Otomatis memakai profil Manual Kustom", fontSize = 11.5.sp, color = colorScheme.onSurfaceVariant)
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LynxSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Cari game atau nama package...",
                    accentColor = colorScheme.primary
                )

                if (apps.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
                    }
                } else if (availableApps.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                        Text("Tidak ada aplikasi yang cocok", fontSize = 12.sp, color = colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(availableApps, key = { it.packageName }) { app ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth().clickable { onAdd(app.packageName) }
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
                                        Text(app.label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(app.packageName, fontSize = 10.2.sp, fontFamily = FontFamily.Monospace, color = colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Icon(Icons.Rounded.AddCircleOutline, contentDescription = "Pilih", tint = colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Tutup") }
        }
    )
}
