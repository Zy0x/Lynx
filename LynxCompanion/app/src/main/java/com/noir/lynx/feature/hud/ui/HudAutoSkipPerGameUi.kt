package com.noir.lynx.feature.hud.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.controls.LynxSlider
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.hud.autoskip.AutoSkipBetaCodec
import com.noir.lynx.feature.hud.autoskip.AutoSkipBetaProfileData
import com.noir.lynx.feature.hud.autoskip.AutoSkipBetaStep
import com.noir.lynx.feature.hud.autoskip.GameSkipBuiltInDef
import com.noir.lynx.feature.hud.autoskip.GameSkipProfileRegistry
import com.noir.lynx.feature.hud.autoskip.GameSkipProfileType
import com.noir.lynx.feature.hud.autoskip.GenshinSkipEngine
import com.noir.lynx.feature.hud.autoskip.InstalledVisionPack
import com.noir.lynx.feature.hud.autoskip.VisionPackStore
import com.noir.lynx.feature.hud.data.HudAppCatalog
import com.noir.lynx.feature.hud.data.HudPerGameConfig
import com.noir.lynx.feature.hud.data.HudPerGameConfigStore
import com.noir.lynx.feature.hud.data.HudPreferences
import com.noir.lynx.feature.hud.data.HudPreferencesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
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
        body = "Tetap satu pintu di katalog Ekstensi Game. Genshin Impact memakai deteksi 2D penuh, sedangkan game lain berstatus BETA dan memakai rekaman in-game + pencocokan area kecil.",
        tip = "Tiap game disimpan terpisah sehingga pengaturan dan hasil rekaman tidak saling bertabrakan."
    ),
    "hub_installed" to AutoSkipInfoTopic(
        title = "Terpasang di Perangkat",
        tag = "Prioritas Utama",
        body = "Game yang terpasang muncul paling atas. Game non-Genshin berlabel BETA karena deteksi otomatis penuhnya belum dikalibrasi secara bawaan.",
        tip = "Ketuk Tambah untuk memasukkan game lain (RPG, gacha, atau visual novel) dengan metode rekam in-game."
    ),
    "hub_presets" to AutoSkipInfoTopic(
        title = "Profil Siap Pakai",
        tag = "Belum Terpasang",
        body = "Daftar profil bawaan untuk game yang saat ini belum terpasang di ponsel. Profil boleh disiapkan dulu dan langsung dipakai setelah gamenya terpasang.",
        tip = "HSR, ZZZ, WuWa, dan HI3 berstatus BETA dan menggunakan rekaman langsung dari dalam game lewat Sidebar Lynx."
    ),
    "hub_pill" to AutoSkipInfoTopic(
        title = "Pil Pemicu In-Game (Bersama)",
        tag = "Kontrol Saat Bermain",
        body = "Pil mengambang kecil hanya muncul saat game target berada di layar penuh. Ketuk pil untuk berganti mode: Siaga, Otomatis (khusus Vision 2D Genshin), atau Jalankan (rekaman BETA).",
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
    "beta_banner" to AutoSkipInfoTopic(
        title = "Mengapa Berlabel BETA?",
        tag = "Status Jujur",
        body = "Game ini belum memiliki profil deteksi otomatis penuh seperti Genshin Impact. Untuk menghindari ketukan meleset atau geser pin di atas kotak polos, gunakan Rekam di Game langsung.",
        tip = "Satu kali rekaman (mis. tombol Skip lalu Konfirmasi) sudah cukup dipakai berulang kali selama posisi tombol tidak berubah."
    ),
    "beta_guide" to AutoSkipInfoTopic(
        title = "Cara Rekam Lewat Sidebar Lynx",
        tag = "Alur In-Game",
        body = "1. Pastikan Overlay Game (HUD) aktif. 2. Buka game dari tombol Buka Game. 3. Saat dialog muncul di game, geser tepi layar untuk membuka Sidebar Lynx → Auto-Skip → Rekam di Game.",
        tip = "Sidebar otomatis menutup selama perekaman agar tidak menghalangi tombol game, lalu muncul kembali setelah menekan Selesai."
    ),
    "beta_steps" to AutoSkipInfoTopic(
        title = "Langkah Rekaman & Potongan Asli",
        tag = "Wajib Rekam In-Game",
        body = "Perekaman tidak dijalankan dari halaman setelan. Buka game dulu dengan Overlay HUD aktif, lalu tekan Rekam di Game dari dalam Sidebar Lynx saat adegan dialog benar-benar tampil.",
        tip = "Setiap langkah menyimpan koordinat, jeda waktu asli (ms), dan potongan gambar mini di sekitar tombol (maksimal 8 langkah)."
    ),
    "beta_match" to AutoSkipInfoTopic(
        title = "Cocokkan Gambar Sebelum Ketuk",
        tag = "Tahan Animasi 3D",
        body = "Sistem tidak membandingkan satu layar penuh (karena karakter dan latar 3D selalu bergerak). Hanya potongan kecil di sekitar lokasi tombol yang diperiksa sebelum mengetuk.",
        tip = "Ambang 82%–88% biasanya paling seimbang: cukup ketat agar tidak salah ketuk saat cutscene selesai, namun tetap tahan efek cahaya/animasi halus."
    ),
    "beta_safety" to AutoSkipInfoTopic(
        title = "Pengaman & Batas Waktu",
        tag = "Kontrol Otomatis",
        body = "Berhenti Saat Jari Menyentuh menahan ketukan sementara saat jari sedang mengontrol game. Batas Waktu Nonstop otomatis menjeda rekaman bila lupa dimatikan.",
        tip = "Gunakan jeda ulang siklus 400–800 ms agar tombol sempat berpindah scene tanpa membebani CPU."
    ),
    "manual_sample" to AutoSkipInfoTopic(
        title = "Bantu Kalibrasi Deteksi 2D",
        tag = "Simpanan Lokal",
        body = "Menyimpan satu tangkapan layar beserta info resolusi secara lokal di folder /sdcard/Lynx/scenes/<game>/ untuk bahan pembuatan profil deteksi 2D khusus game ini di pembaruan mendatang.",
        tip = "File hanya tersimpan di penyimpanan internal ponsel dan tidak dikirim ke mana pun secara otomatis."
    ),
    "vision_pack" to AutoSkipInfoTopic(
        title = "Vision Pack (Add-on Rule Deklaratif)",
        tag = "Schema v1 · Aman Tanpa Kode",
        body = "Format standar berbasis JSON (atau bundel .zip berisi rules.json + patches/*.png) agar pengembang maupun komunitas dapat menambahkan deteksi Native Vision untuk game lain tanpa rebuild APK.",
        tip = "Template resmi, JSON Schema, contoh HSR/Genshin, dan prompt AI tersedia di folder repo docs/autoskip-vision-sdk/. Gunakan tombol Uji Dry-Run di Sidebar Lynx saat game terbuka untuk memeriksa kecocokan tanpa mengetuk layar."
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
 * Keeps one clean catalog door while isolating Vision 2D (Genshin) from BETA in-game recorded patch profiles.
 */
@Composable
internal fun AutoSkipPerGameScreen(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    context: Context,
    hasCustomPillPos: Boolean,
    onResetPillPos: () -> Unit,
    isHudActive: Boolean = false,
    onToggleHud: (Boolean) -> Unit = {}
) {
    val perGameStore = remember(context) { HudPerGameConfigStore(context) }
    val coroutineScope = rememberCoroutineScope()
    var configVersion by remember { mutableIntStateOf(0) }
    var selectedGameId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddGameDialog by remember { mutableStateOf(false) }
    var activeInfoKey by remember { mutableStateOf<String?>(null) }
    var confirmRemoveEntry by remember { mutableStateOf<AutoSkipGameEntry?>(null) }
    var packImportMessage by remember { mutableStateOf<Pair<String, String>?>(null) }

    val installedPacks = remember(context, prefs.autoSkipVisionPacksRev) {
        VisionPackStore.listInstalled(context)
    }
    val packPackages = remember(installedPacks) {
        installedPacks.flatMap { it.pack.packages }.toSet()
    }
    val packByPkg = remember(installedPacks) {
        buildMap<String, InstalledVisionPack> {
            installedPacks.forEach { inst ->
                inst.pack.packages.forEach { pkg ->
                    put(pkg.lowercase(), inst)
                }
            }
        }
    }

    val importPackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) {
                VisionPackStore.importFromUri(context, uri)
            }
            if (result.ok && result.pack != null) {
                val p = result.pack
                store.bumpVisionPacksRev()
                // Ensure imported pack packages appear in Hub even if not built-in
                val missingCustom = p.packages.filter { pkg ->
                    GameSkipProfileRegistry.resolveBuiltInByPackage(pkg) == null
                }
                if (missingCustom.isNotEmpty()) {
                    store.setAutoSkipCustomPackages(prefs.autoSkipCustomPackages + missingCustom)
                }
                val warnSuffix = if (result.warnings.isNotEmpty()) {
                    "\n\nCatatan:\n• " + result.warnings.joinToString("\n• ")
                } else ""
                packImportMessage = "Vision Pack Terpasang" to
                    "${p.name} v${p.version} (${p.rules.size} rule, ${p.excludeWhen.size} guard) siap diuji via Uji Dry-Run di Sidebar Lynx.$warnSuffix"
                configVersion += 1
            } else {
                val details = result.errors.take(6).joinToString("\n• ")
                packImportMessage = "Impor Gagal" to
                    "File tidak memenuhi skema Lynx Vision Pack v1:\n• $details"
            }
        }
    }

    val launchPackImporter: () -> Unit = {
        runCatching {
            importPackLauncher.launch(arrayOf("application/json", "application/zip", "application/octet-stream"))
        }.onFailure {
            Toast.makeText(context, "Tidak dapat membuka pemilih file", Toast.LENGTH_SHORT).show()
        }
    }

    val entries = remember(context, prefs.autoSkipCustomPackages, packPackages) {
        buildGameEntries(context, prefs.autoSkipCustomPackages + packPackages)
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
                packByPkg = packByPkg,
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
                onImportPack = launchPackImporter,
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
                val betaData = remember(activeEntry.primaryPackage, prefs.autoSkipBetaProfilesJson) {
                    AutoSkipBetaCodec.readProfileForPackage(
                        prefs.autoSkipBetaProfilesJson,
                        activeEntry.primaryPackage
                    )
                }
                BetaInGameProfileDetail(
                    entry = activeEntry,
                    betaData = betaData,
                    installedPack = packByPkg[activeEntry.primaryPackage.lowercase()],
                    context = context,
                    enabledForGame = enabledForGame,
                    isHudActive = isHudActive,
                    onToggleHud = onToggleHud,
                    onBack = { selectedGameId = null },
                    onToggleEnabled = { next ->
                        saveGameConfig(activeEntry, perGameStore, store) { it.copy(autoSkipEnabled = next) }
                        configVersion += 1
                        if (next && !prefs.autoSkipEnabled) {
                            store.setAutoSkipEnabled(true)
                        }
                    },
                    onSaveBeta = { nextData ->
                        activeEntry.packages.forEach { pkg ->
                            store.setAutoSkipBetaProfile(pkg, nextData)
                        }
                        configVersion += 1
                    },
                    onImportPack = launchPackImporter,
                    onRemovePack = { packId ->
                        if (VisionPackStore.removePack(context, packId)) {
                            store.bumpVisionPacksRev()
                            configVersion += 1
                            Toast.makeText(context, "Vision Pack dihapus", Toast.LENGTH_SHORT).show()
                        }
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

    packImportMessage?.let { (title, message) ->
        AlertDialog(
            onDismissRequest = { packImportMessage = null },
            title = { Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = message,
                    fontSize = 12.6.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 17.5.sp
                )
            },
            confirmButton = {
                FilledTonalButton(onClick = { packImportMessage = null }, shape = CircleShape) {
                    Text("Mengerti", fontWeight = FontWeight.Bold)
                }
            }
        )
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
                    val existingBeta = AutoSkipBetaCodec.readProfileForPackage(
                        prefs.autoSkipBetaProfilesJson,
                        victim.primaryPackage
                    )
                    existingBeta.steps.forEach { step ->
                        step.patchPath?.let { path -> runCatching { File(path).delete() } }
                    }
                    store.setAutoSkipBetaProfile(victim.primaryPackage, null)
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
    packByPkg: Map<String, InstalledVisionPack>,
    configVersion: Int,
    hasCustomPillPos: Boolean,
    onMasterToggle: (Boolean) -> Unit,
    onToggleGame: (AutoSkipGameEntry, Boolean) -> Unit,
    onOpenGame: (AutoSkipGameEntry) -> Unit,
    onOpenAddDialog: () -> Unit,
    onImportPack: () -> Unit,
    onToggleHaptic: (Boolean) -> Unit,
    onResetPillPos: () -> Unit,
    onOpenInfo: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current

    val installedEntries = remember(entries) { entries.filter { it.installed || it.isCustom } }
    val presetEntries = remember(entries) { entries.filter { !it.installed && !it.isCustom } }
    val visionCount = remember(entries) { entries.count { it.profileType == GameSkipProfileType.VISION_GENSHIN } }
    val betaCount = entries.size - visionCount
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
                        label = "$visionCount Penuh",
                        bg = semantic.safeContainer.copy(alpha = 0.6f),
                        fg = semantic.onSafeContainer,
                        border = semantic.safe.copy(alpha = 0.4f),
                        modifier = Modifier.weight(1f)
                    )
                    StatusPillChip(
                        label = "$betaCount BETA",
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = onImportPack,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Impor Vision Pack (.json / .zip)", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    AutoSkipInfoIconButton("vision_pack", "Vision Pack", onOpenInfo)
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
                        text = "Belum ada profil game bawaan yang terdeteksi terpasang. Ketuk Tambah untuk memilih game lain sebagai profil BETA (Rekam In-Game).",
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
                        installedPack = packByPkg[entry.primaryPackage.lowercase()],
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
                        installedPack = packByPkg[entry.primaryPackage.lowercase()],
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
    installedPack: InstalledVisionPack? = null,
    masterOn: Boolean,
    gameEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpen: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val isGenshin = entry.profileType == GameSkipProfileType.VISION_GENSHIN
    val hasPack = !isGenshin && installedPack != null
    val highlighted = masterOn && gameEnabled
    val speedMs = cfg.autoSkipSpeedMs ?: if (isGenshin) prefs.autoSkipSpeedMs else (entry.builtInDef?.defaultSpeedMs ?: 220L)
    val betaData = remember(isGenshin, entry.primaryPackage, prefs.autoSkipBetaProfilesJson) {
        if (isGenshin) AutoSkipBetaProfileData()
        else AutoSkipBetaCodec.readProfileForPackage(prefs.autoSkipBetaProfilesJson, entry.primaryPackage)
    }
    val extraMeta = when {
        isGenshin -> {
            val pickOn = cfg.autoPickupEnabled ?: prefs.autoPickupEnabled
            if (pickOn) "Auto Pick-Up aktif" else "$speedMs ms"
        }
        hasPack -> {
            val p = installedPack!!.pack
            "${p.rules.size} rule · ${p.excludeWhen.size} guard"
        }
        betaData.steps.isNotEmpty() -> {
            val count = betaData.steps.size
            if (betaData.matchPatch) "$count langkah · cocok ${betaData.similarityPct}%"
            else "$count langkah · posisi saja"
        }
        else -> "Belum direkam"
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
                        color = when {
                            isGenshin -> semantic.safeContainer
                            hasPack && !installedPack!!.pack.draft -> colorScheme.primaryContainer
                            else -> semantic.warnContainer
                        },
                        border = if (isGenshin) null else BorderStroke(
                            0.6.dp,
                            (if (hasPack && !installedPack!!.pack.draft) colorScheme.primary else semantic.warn).copy(alpha = 0.4f)
                        )
                    ) {
                        Text(
                            text = when {
                                isGenshin -> "Penuh · Vision 2D"
                                hasPack && installedPack!!.pack.draft -> "Vision Pack · Draft"
                                hasPack -> "Vision Pack"
                                else -> "BETA"
                            },
                            fontSize = 10.sp,
                            fontWeight = if (isGenshin) FontWeight.SemiBold else FontWeight.Bold,
                            color = when {
                                isGenshin -> semantic.onSafeContainer
                                hasPack && !installedPack!!.pack.draft -> colorScheme.onPrimaryContainer
                                else -> semantic.onWarnContainer
                            },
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
private fun BetaInGameProfileDetail(
    entry: AutoSkipGameEntry,
    betaData: AutoSkipBetaProfileData,
    installedPack: InstalledVisionPack? = null,
    context: Context,
    enabledForGame: Boolean,
    isHudActive: Boolean,
    onToggleHud: (Boolean) -> Unit,
    onBack: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onSaveBeta: (AutoSkipBetaProfileData) -> Unit,
    onImportPack: () -> Unit = {},
    onRemovePack: (String) -> Unit = {},
    onRequestRemove: (() -> Unit)?,
    onOpenInfo: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val semantic = LocalLynxSemanticColors.current
    val scope = rememberCoroutineScope()
    val slug = remember(entry.primaryPackage) { GameSkipProfileRegistry.sanitizeSceneSlug(entry.primaryPackage) }
    val hasSteps = betaData.steps.isNotEmpty()
    var savingSample by remember { mutableStateOf(false) }
    var showPackRules by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ProfileDetailBackHeader(
            title = entry.displayName,
            subtitle = if (installedPack != null) {
                "Vision Pack v${installedPack.pack.version} · ${installedPack.pack.rules.size} rule"
            } else {
                "BETA · Rekam In-Game"
            },
            enabled = enabledForGame,
            onBack = onBack,
            onToggleEnabled = onToggleEnabled
        )

        // Declarative Vision Pack v1 add-on card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(
                0.9.dp,
                if (installedPack != null) colorScheme.primary.copy(alpha = 0.45f)
                else colorScheme.outlineVariant.copy(alpha = 0.7f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Vision Pack (Rule Add-on)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    AutoSkipInfoIconButton("vision_pack", "Vision Pack", onOpenInfo)
                    if (installedPack != null) {
                        Surface(
                            shape = CircleShape,
                            color = if (installedPack.pack.draft) semantic.warnContainer else colorScheme.primaryContainer
                        ) {
                            Text(
                                text = if (installedPack.pack.draft) "Draft" else "Aktif",
                                fontSize = 9.8.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (installedPack.pack.draft) semantic.onWarnContainer else colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                if (installedPack == null) {
                    Text(
                        text = "Belum ada add-on rule deklaratif untuk ${entry.displayName}. Impor file rules.json atau .lynxskip.zip (template di docs/autoskip-vision-sdk/).",
                        fontSize = 10.9.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 15.sp
                    )
                    FilledTonalButton(
                        onClick = onImportPack,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Impor Vision Pack (.json / .zip)", fontSize = 11.6.sp, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    val p = installedPack.pack
                    Text(
                        text = "${p.name} v${p.version} · oleh ${p.author} · ${p.coordinateMode.wireName}",
                        fontSize = 11.2.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = "${p.rules.size} rule deteksi · ${p.excludeWhen.size} guard anti salah ketuk · uji Dry-Run dari Sidebar Lynx saat game terbuka.",
                        fontSize = 10.6.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 14.5.sp
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { showPackRules = !showPackRules },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                        ) {
                            Icon(
                                if (showPackRules) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (showPackRules) "Tutup Rule" else "Lihat Rule", fontSize = 11.2.sp, fontWeight = FontWeight.SemiBold)
                        }
                        FilledTonalButton(
                            onClick = { onRemovePack(p.id) },
                            shape = CircleShape,
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp), tint = colorScheme.error)
                            Spacer(Modifier.width(4.dp))
                            Text("Hapus", fontSize = 11.2.sp, color = colorScheme.error, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (showPackRules) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            p.rules.forEach { r ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "p=${r.priority} · ${r.id} (${r.scene.wireName} → ${r.action.type.wireName})",
                                        fontSize = 10.2.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Amber BETA banner (shown only when no Vision Pack is installed, avoiding visual clutter)
        if (installedPack == null) Surface(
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(shape = CircleShape, color = semantic.warn) {
                        Text(
                            text = "BETA",
                            fontSize = 9.8.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = semantic.onWarn,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            maxLines = 1
                        )
                    }
                    Text(
                        text = "Belum didukung penuh otomatis",
                        fontSize = 12.2.sp,
                        fontWeight = FontWeight.Bold,
                        color = semantic.warn,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    AutoSkipInfoIconButton("beta_banner", "Status BETA", onOpenInfo)
                }
                Text(
                    text = "Perekaman hanya bisa dilakukan saat berada di dalam game lewat Sidebar Lynx agar posisi, jeda, dan potongan gambar tombol sesuai kondisi nyata.",
                    fontSize = 11.sp,
                    color = colorScheme.onSurface.copy(alpha = 0.88f),
                    lineHeight = 15.sp
                )
            }
        }

        // Strict in-game recording 3-step guide + open game CTA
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
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Panduan Rekam di Dalam Game",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = "Harus dibuka lewat HUD/Sidebar Lynx saat game tampil.",
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    AutoSkipInfoIconButton("beta_guide", "Panduan Sidebar", onOpenInfo)
                }

                // Step 1: live HUD toggle row
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (isHudActive) semantic.safeContainer else semantic.warnContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "1",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isHudActive) semantic.onSafeContainer else semantic.onWarnContainer
                            )
                        }
                        Text(
                            text = if (isHudActive) "Overlay Game (HUD) sudah aktif" else "Aktifkan Overlay Game (HUD) dulu",
                            fontSize = 11.4.sp,
                            color = colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            onClick = { onToggleHud(!isHudActive) },
                            shape = CircleShape,
                            color = if (isHudActive) semantic.safeContainer.copy(alpha = 0.7f) else semantic.warn,
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 11.dp)
                            ) {
                                Text(
                                    text = if (isHudActive) "Aktif" else "Aktifkan",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isHudActive) semantic.onSafeContainer else semantic.onWarn
                                )
                            }
                        }
                    }
                }

                // Step 2
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(22.dp).clip(CircleShape).background(colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("2", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onPrimaryContainer)
                        }
                        Text(
                            text = "Buka ${entry.displayName} sampai adegan dialog muncul",
                            fontSize = 11.4.sp,
                            color = colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Step 3
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(22.dp).clip(CircleShape).background(colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("3", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = colorScheme.onPrimaryContainer)
                        }
                        Text(
                            text = "Geser tepi layar → Sidebar Lynx → Rekam di Game",
                            fontSize = 11.4.sp,
                            color = colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Button(
                    onClick = {
                        if (!isHudActive) {
                            onToggleHud(true)
                            Toast.makeText(
                                context,
                                "HUD diaktifkan otomatis sebelum membuka game",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        val launchIntent = context.packageManager.getLaunchIntentForPackage(entry.primaryPackage)
                        if (launchIntent != null) {
                            runCatching {
                                context.startActivity(launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }.onFailure {
                                Toast.makeText(context, "Gagal membuka ${entry.displayName}", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            Toast.makeText(
                                context,
                                "${entry.displayName} belum terpasang di perangkat",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Buka ${entry.displayName} (Siapkan HUD)",
                        fontSize = 12.2.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Recorded steps & real cropped patch thumbnails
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
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (hasSteps) "Rekaman In-Game Tersimpan" else "Belum Ada Rekaman",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = if (hasSteps) {
                                "Siap dijalankan dari Sidebar atau pil in-game saat ${entry.displayName} terbuka."
                            } else {
                                "Rekam dari Sidebar Lynx setelah masuk ke dalam game."
                            },
                            fontSize = 11.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                    AutoSkipInfoIconButton("beta_steps", "Langkah Rekaman", onOpenInfo)
                }

                if (hasSteps) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        betaData.steps.forEachIndexed { idx, step ->
                            BetaStepRowCard(
                                index = idx + 1,
                                step = step,
                                onDelete = {
                                    step.patchPath?.let { path -> runCatching { File(path).delete() } }
                                    val remaining = betaData.steps.toMutableList().apply { removeAt(idx) }
                                    onSaveBeta(betaData.copy(steps = remaining))
                                }
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        FilledTonalButton(
                            onClick = {
                                betaData.steps.forEach { step ->
                                    step.patchPath?.let { path -> runCatching { File(path).delete() } }
                                }
                                onSaveBeta(betaData.copy(steps = emptyList()))
                                Toast.makeText(context, "Rekaman dihapus", Toast.LENGTH_SHORT).show()
                            },
                            shape = CircleShape,
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp), tint = colorScheme.error)
                            Spacer(Modifier.width(5.dp))
                            Text("Hapus Rekaman", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = colorScheme.error)
                        }
                    }
                } else {
                    val dashColor = colorScheme.outlineVariant.copy(alpha = 0.7f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colorScheme.surfaceContainerLowest)
                            .drawBehind {
                                drawRoundRect(
                                    color = dashColor,
                                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                                    style = Stroke(
                                        width = 1.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                                    )
                                )
                            }
                            .padding(horizontal = 14.dp, vertical = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Menunggu rekaman dari dalam game",
                                fontSize = 11.8.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Buka ${entry.displayName} dulu lalu pilih Rekam di Game dari Sidebar Lynx.",
                                fontSize = 10.4.sp,
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        // Template patch matching toggle & similarity threshold slider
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
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Cocokkan Gambar Tombol",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            )
                            AutoSkipInfoIconButton("beta_match", "Cocokkan Gambar", onOpenInfo)
                        }
                        Text(
                            text = "Hanya memeriksa area kecil sekitar tombol (aman walau latar 3D bergerak).",
                            fontSize = 10.8.sp,
                            color = colorScheme.onSurfaceVariant,
                            lineHeight = 14.5.sp
                        )
                    }
                    Switch(
                        checked = betaData.matchPatch,
                        onCheckedChange = { next -> onSaveBeta(betaData.copy(matchPatch = next)) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }

                if (betaData.matchPatch) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.45f), thickness = 0.7.dp)
                    LynxSlider(
                        label = "Ambang kemiripan minimum",
                        value = betaData.similarityPct.toFloat(),
                        onValueChange = { v ->
                            val snapped = v.roundToInt().coerceIn(
                                AutoSkipBetaCodec.MIN_SIMILARITY_PCT,
                                AutoSkipBetaCodec.MAX_SIMILARITY_PCT
                            )
                            onSaveBeta(betaData.copy(similarityPct = snapped))
                        },
                        valueRange = AutoSkipBetaCodec.MIN_SIMILARITY_PCT.toFloat()..AutoSkipBetaCodec.MAX_SIMILARITY_PCT.toFloat(),
                        displayValue = "${betaData.similarityPct}%",
                        formatDisplay = { "${it.roundToInt()}%" },
                        accentColor = colorScheme.primary
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("60% (Longgar)", fontSize = 10.sp, color = colorScheme.onSurfaceVariant)
                        Text("85% (Disarankan)", fontSize = 10.sp, color = colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        Text("98% (Ketat)", fontSize = 10.sp, color = colorScheme.onSurfaceVariant)
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = semantic.warnContainer.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Mode posisi & jeda saja aktif: tidak mengecek gambar tombol sebelum mengetuk.",
                            fontSize = 10.8.sp,
                            color = semantic.onWarnContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // Safety & loop delay card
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Pengaman & Jeda Ulang",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                    AutoSkipInfoIconButton("beta_safety", "Pengaman", onOpenInfo)
                }

                AutoSkipSwitchRow(
                    title = "Berhenti Saat Jari Menyentuh",
                    subtitle = "Jeda otomatis saat tangan aktif bermain.",
                    checked = betaData.touchYield,
                    onCheckedChange = { next -> onSaveBeta(betaData.copy(touchYield = next)) }
                )

                LynxSlider(
                    label = "Jeda ulang siklus",
                    value = betaData.loopDelayMs.toFloat(),
                    onValueChange = { v ->
                        val snapped = ((v / 50f).roundToInt() * 50L).coerceIn(200L, 2000L)
                        onSaveBeta(betaData.copy(loopDelayMs = snapped))
                    },
                    valueRange = 200f..2000f,
                    displayValue = "${betaData.loopDelayMs} ms",
                    formatDisplay = { "${it.roundToInt()} ms" },
                    accentColor = colorScheme.primary
                )

                Text(
                    text = "Batas Waktu Nonstop",
                    fontSize = 12.2.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30 to "30 dtk", 60 to "60 dtk", 120 to "120 dtk").forEach { (sec, label) ->
                        AutoSkipChoiceChip(
                            label = label,
                            selected = betaData.manualTimeoutSec == sec,
                            shape = CircleShape,
                            onClick = { onSaveBeta(betaData.copy(manualTimeoutSec = sec)) },
                            modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                        )
                    }
                }
            }
        }

        // Calibration sample saver (retained for building real 2D profiles later)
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
                                    mode = "BETA_SAMPLE",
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

@Composable
private fun BetaStepRowCard(
    index: Int,
    step: AutoSkipBetaStep,
    onDelete: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val thumb = remember(step.patchPath) {
        step.patchPath?.let { path ->
            runCatching {
                val f = File(path)
                if (f.exists() && f.length() > 0L) BitmapFactory.decodeFile(path)?.asImageBitmap() else null
            }.getOrNull()
        }
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.6.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(64.dp)
                    .height(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colorScheme.surfaceContainerLowest),
                contentAlignment = Alignment.Center
            ) {
                if (thumb != null) {
                    Image(
                        bitmap = thumb,
                        contentDescription = "Potongan ${step.label}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.TouchApp,
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier.size(18.dp).clip(CircleShape).background(colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "$index",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = colorScheme.onPrimary
                        )
                    }
                    Text(
                        text = step.label,
                        fontSize = 12.2.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val delayLabel = if (step.delayBeforeMs >= 1000L) {
                    String.format(Locale.US, "%.1f dtk", step.delayBeforeMs / 1000f)
                } else {
                    "${step.delayBeforeMs} ms"
                }
                Text(
                    text = "${(step.xRatio * 100f).roundToInt()}%, ${(step.yRatio * 100f).roundToInt()}% · jeda $delayLabel",
                    fontSize = 10.4.sp,
                    fontFamily = FontFamily.Monospace,
                    color = colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Hapus langkah $index",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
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
                Text("Otomatis memakai profil BETA (Rekam In-Game)", fontSize = 11.5.sp, color = colorScheme.onSurfaceVariant)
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
