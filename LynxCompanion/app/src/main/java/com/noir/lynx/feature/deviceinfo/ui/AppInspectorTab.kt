package com.noir.lynx.feature.deviceinfo.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.provider.Settings
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.feature.deviceinfo.model.AppDetailPayload
import com.noir.lynx.feature.deviceinfo.model.AppEntrySummary
import com.noir.lynx.feature.deviceinfo.model.DetailSheetItem
import com.noir.lynx.feature.deviceinfo.model.DetailSheetPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private object AppIconCache {
    val cache = LruCache<String, ImageBitmap>(120)
}

@Composable
private fun RememberedAppIcon(packageName: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var bitmap by remember(packageName) { mutableStateOf(AppIconCache.cache.get(packageName)) }

    LaunchedEffect(packageName) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val d = context.packageManager.getApplicationIcon(packageName)
                    val sz = 144
                    val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(bmp)
                    d.setBounds(0, 0, sz, sz)
                    d.draw(canvas)
                    bmp.asImageBitmap()
                }.getOrNull()
            }
            if (loaded != null) {
                AppIconCache.cache.put(packageName, loaded)
                bitmap = loaded
            }
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = null,
            modifier = modifier.clip(RoundedCornerShape(10.dp))
        )
    } else {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Android,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

internal fun LazyListScope.appsInspectorTabItems(
    apps: List<AppEntrySummary>,
    globalQuery: String,
    appSearchQuery: String,
    onAppSearchChange: (String) -> Unit,
    filterMode: Int, // 0=User, 1=System, 2=Disabled, 3=All
    onFilterChange: (Int) -> Unit,
    sortMode: Int, // 0=Name, 1=Updated, 2=Size, 3=SDK
    onSortChange: (Int) -> Unit,
    onSelectApp: (AppEntrySummary) -> Unit,
    isLoadingApps: Boolean = false
): Boolean {
    val userCnt = apps.count { !it.isSystem }
    val sysCnt = apps.size - userCnt
    val disCnt = apps.count { !it.isEnabled }
    val effQuery = (if (globalQuery.isNotBlank()) globalQuery else appSearchQuery).trim()

    if (globalQuery.isBlank()) {
        item(key = "apps_search_bar") {
            OutlinedTextField(
                value = appSearchQuery,
                onValueChange = onAppSearchChange,
                placeholder = {
                    Text(
                        "Cari nama atau paket aplikasi...",
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = if (appSearchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { onAppSearchChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = localizedUiText("Hapus"), modifier = Modifier.size(18.dp))
                        }
                    }
                } else null,
                singleLine = true,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        item(key = "apps_filter_row") {
            LazyRow(
                modifier = Modifier.fillMaxWidth().guardParentPagerSwipe(),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val filters = if (apps.isEmpty()) {
                    listOf(
                        "Pengguna" to 0,
                        "Sistem" to 1,
                        "Nonaktif" to 2,
                        "Semua" to 3
                    )
                } else {
                    listOf(
                        "Pengguna ($userCnt)" to 0,
                        "Sistem ($sysCnt)" to 1,
                        "Nonaktif ($disCnt)" to 2,
                        "Semua (${apps.size})" to 3
                    )
                }
                items(filters.size) { idx ->
                    val (lbl, mode) = filters[idx]
                    FilterChip(
                        selected = filterMode == mode,
                        onClick = { onFilterChange(mode) },
                        label = { Text(lbl, fontSize = 12.sp) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }
    }

    val filtered = apps.asSequence()
        .filter { app ->
            val passFilter = when {
                globalQuery.isNotBlank() -> true
                filterMode == 0 -> !app.isSystem
                filterMode == 1 -> app.isSystem
                filterMode == 2 -> !app.isEnabled
                else -> true
            }
            val passQuery = effQuery.isEmpty() || matchesQueryTokens(effQuery, app.appName, app.packageName)
            passFilter && passQuery
        }
        .let { seq ->
            when (sortMode) {
                1 -> seq.sortedByDescending { it.lastUpdateTime }
                2 -> seq.sortedByDescending { it.apkSizeBytes }
                3 -> seq.sortedByDescending { it.targetSdk }
                else -> seq.sortedBy { it.appName.lowercase(Locale.getDefault()) }
            }
        }
        .toList()

    if (globalQuery.isNotBlank() && filtered.isEmpty()) {
        if (isLoadingApps) {
            item(key = "apps_global_loading") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Memuat daftar aplikasi untuk pencarian...",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return true
        }
        return false
    }

    item(key = "apps_hdr") {
        val sortLabels = remember { listOf("A–Z", "Terbaru", "Ukuran", "Target SDK") }
        var sortMenuExpanded by remember { mutableStateOf(false) }
        val activeSortIdx = sortMode.coerceIn(0, sortLabels.lastIndex)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Daftar Aplikasi (${filtered.size})",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            if (globalQuery.isBlank()) {
                Box {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .semantics { role = Role.Button }
                            .clickable { sortMenuExpanded = true }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = sortLabels[activeSortIdx],
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false }
                    ) {
                        sortLabels.forEachIndexed { idx, label ->
                            val isSelected = idx == activeSortIdx
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = label,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                trailingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else null,
                                onClick = {
                                    sortMenuExpanded = false
                                    onSortChange(idx)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (filtered.isEmpty()) {
        item(key = "apps_empty_state") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Tidak ada aplikasi yang cocok",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (apps.isEmpty()) {
                            "Belum ada daftar aplikasi yang tersedia."
                        } else {
                            "Coba ubah kata kunci pencarian atau pilih filter tab lain."
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        return true
    }

    items(filtered.size, key = { i -> "app_${filtered[i].packageName}" }) { i ->
        val app = filtered[i]
        val shape = m3RowShape(positionForIndex(i, filtered.size))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 1.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainer, shape)
                .clickable { onSelectApp(app) }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 64.dp)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RememberedAppIcon(
                    app.packageName,
                    modifier = Modifier
                        .size(38.dp)
                        .alpha(if (app.isEnabled) 1f else 0.55f)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = app.appName,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (app.isEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (!app.isEnabled) {
                            M3StatusBadge(text = "Nonaktif", tone = StatusTone.NEUTRAL)
                        }
                        if (app.isDebuggable) {
                            M3StatusBadge(text = "Debuggable", tone = StatusTone.WARN)
                        }
                    }
                    Text(
                        text = app.packageName,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val verText = app.versionName.takeIf { it.isNotBlank() }?.let { "v$it" } ?: "—"
                    val metaLeft = "$verText · API ${app.targetSdk} · ${app.primaryAbi}"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = metaLeft,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (app.apkSizeReadable.isNotBlank()) {
                            Text(
                                text = app.apkSizeReadable,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
    return true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailBottomSheet(
    detail: AppDetailPayload,
    onDismiss: () -> Unit,
    onOpenSubSheet: (DetailSheetPayload) -> Unit,
    onCopied: (String) -> Unit
) {
    val context = LocalContext.current
    val s = detail.summary
    val sdf = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
        ) {
            // Header with App Icon + Quick Actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RememberedAppIcon(s.packageName, modifier = Modifier.size(46.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            s.appName,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (!s.isEnabled) M3StatusBadge("Nonaktif", StatusTone.NEUTRAL)
                        if (s.isDebuggable) M3StatusBadge("Debuggable", StatusTone.WARN)
                    }
                    Text(
                        s.packageName,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Tutup") }
            }

            // Quick Actions Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    onClick = {
                        runCatching {
                            val launch = context.packageManager.getLaunchIntentForPackage(s.packageName)
                            if (launch != null) {
                                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(launch)
                            } else {
                                onCopied("Aplikasi ini tidak memiliki halaman utama (Launcher Activity)")
                            }
                        }.onFailure { e ->
                            onCopied("Gagal membuka aplikasi: ${e.message ?: e.javaClass.simpleName}")
                        }
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Text(
                        "Buka",
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilledTonalButton(
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    onClick = {
                        runCatching {
                            val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:${s.packageName}")
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(i)
                        }.onFailure { e ->
                            onCopied("Gagal membuka Pengaturan: ${e.message ?: e.javaClass.simpleName}")
                        }
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Text(
                        "Pengaturan",
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilledTonalButton(
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    onClick = {
                        runCatching {
                            val i = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${s.packageName}")).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(i)
                        }.onFailure {
                            runCatching {
                                val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${s.packageName}")).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(web)
                            }.onFailure { e ->
                                onCopied("Play Store tidak tersedia: ${e.message ?: e.javaClass.simpleName}")
                            }
                        }
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Text(
                        "Play Store",
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp)
            ) {
                val versionLabel = s.versionName.takeIf { it.isNotBlank() }?.let { "v$it (Code ${s.versionCode})" } ?: "—"
                val apkSizeLabel = "${s.apkSizeReadable}${if (s.splitCount > 0) " (+${s.splitCount} split)" else ""}"

                // 1) Ringkasan & Status (user-first)
                val summaryEntries = listOf(
                    SpecEntry(
                        label = "Tipe & Status",
                        value = "${if (s.isSystem) "Aplikasi Sistem" else "Aplikasi Pengguna"} · ${if (s.isEnabled) "Aktif" else "Nonaktif"}",
                        badgeText = when {
                            s.isDebuggable -> "Debuggable"
                            !s.isEnabled -> "Nonaktif"
                            else -> "Normal"
                        },
                        badgeTone = when {
                            s.isDebuggable -> StatusTone.WARN
                            !s.isEnabled -> StatusTone.NEUTRAL
                            else -> StatusTone.SAFE
                        },
                        hint = if (s.isDebuggable) "Mode debug aktif — normal hanya untuk aplikasi pengembangan." else null
                    ),
                    SpecEntry("Versi", versionLabel),
                    SpecEntry("Ukuran APK", apkSizeLabel, forceStacked = apkSizeLabel.length > 20),
                    SpecEntry("Sumber Instalasi", s.installerSource),
                    SpecEntry("Pertama Dipasang", if (s.firstInstallTime > 0) sdf.format(Date(s.firstInstallTime)) else "—"),
                    SpecEntry("Terakhir Diperbarui", if (s.lastUpdateTime > 0) sdf.format(Date(s.lastUpdateTime)) else "—")
                )
                renderSpecGroup(
                    keyPrefix = "appdet_summary",
                    sectionTitle = "Ringkasan & Status",
                    entries = summaryEntries,
                    query = "",
                    privacyShield = false,
                    onCopied = onCopied,
                    sectionHint = "Tahan baris untuk menyalin."
                )

                // 2) Izin Aplikasi drill-down
                val totalPerms = detail.permissionsGranted.size + detail.permissionsDenied.size
                val permsItems = listOf(
                    DrillItemSpec(
                        key = "appdet_perms",
                        title = "Izin Aplikasi (Permissions)",
                        subtitle = "${detail.permissionsGranted.size} Diizinkan · ${detail.permissionsDenied.size} Tidak diizinkan",
                        trailingText = if (totalPerms > 0) "$totalPerms izin" else "Kosong",
                        enabled = totalPerms > 0,
                        onClick = {
                            val items = detail.permissionsGranted.map {
                                DetailSheetItem(it.substringAfterLast('.'), it, "DIIZINKAN", mono = true)
                            } + detail.permissionsDenied.map {
                                DetailSheetItem(it.substringAfterLast('.'), it, "TIDAK DIIZINKAN", mono = true)
                            }
                            onOpenSubSheet(DetailSheetPayload("Izin Aplikasi · ${s.appName}", "$totalPerms izin diminta", true, items))
                        }
                    )
                )
                renderDrillGroup("appdet_perms_grp", "Izin Aplikasi", permsItems, "")

                // 3) Identitas Teknis & Path
                val techEntries = listOf(
                    SpecEntry("Package Name", s.packageName, mono = true),
                    SpecEntry("Target SDK", "API ${s.targetSdk}"),
                    SpecEntry("Min SDK", if (s.minSdk > 0) "API ${s.minSdk}" else "—"),
                    SpecEntry("Arsitektur ABI", s.primaryAbi, mono = true),
                    SpecEntry("UID Linux", detail.uid.toString(), mono = true),
                    SpecEntry("APK Path", detail.sourceDir, mono = true),
                    SpecEntry("Data Directory", detail.dataDir, mono = true)
                )
                renderSpecGroup(
                    keyPrefix = "appdet_tech",
                    sectionTitle = "Identitas Teknis & Path",
                    entries = techEntries,
                    query = "",
                    privacyShield = false,
                    onCopied = onCopied,
                    sectionHint = "Tahan baris untuk menyalin."
                )

                // 4) Sertifikat Tanda Tangan APK
                val certEntries = listOf(
                    SpecEntry("Signing SHA-256", detail.signingSha256, mono = true),
                    SpecEntry("Subject / Issuer", detail.signingIssuer, mono = true),
                    SpecEntry("Masa Berlaku Sertifikat", detail.signingValidity)
                )
                renderSpecGroup(
                    keyPrefix = "appdet_cert",
                    sectionTitle = "Sertifikat Tanda Tangan APK",
                    entries = certEntries,
                    query = "",
                    privacyShield = false,
                    onCopied = onCopied,
                    sectionHint = "Tahan baris untuk menyalin."
                )

                // 5) Komponen Internal APK
                val totalBg = detail.services.size + detail.receivers.size + detail.providers.size
                val compItems = listOf(
                    DrillItemSpec(
                        key = "appdet_acts",
                        title = "Activities",
                        subtitle = if (detail.activities.isNotEmpty()) "Layar UI terdaftar di AndroidManifest" else "Tidak ada activity diekspos",
                        trailingText = if (detail.activities.isNotEmpty()) "${detail.activities.size}" else "0",
                        enabled = detail.activities.isNotEmpty(),
                        onClick = {
                            onOpenSubSheet(DetailSheetPayload("Activities · ${s.appName}", "${detail.activities.size} activity", true, detail.activities.map { DetailSheetItem(it, mono = true) }))
                        }
                    ),
                    DrillItemSpec(
                        key = "appdet_srvs",
                        title = "Services & Receivers",
                        subtitle = if (totalBg > 0) "${detail.services.size} Services · ${detail.receivers.size} Receivers · ${detail.providers.size} Providers" else "Tidak ada komponen latar terdaftar",
                        trailingText = if (totalBg > 0) "$totalBg" else "0",
                        enabled = totalBg > 0,
                        onClick = {
                            val items = detail.services.map { DetailSheetItem(it, tag = "SERVICE", mono = true) } +
                                detail.receivers.map { DetailSheetItem(it, tag = "RECEIVER", mono = true) } +
                                detail.providers.map { DetailSheetItem(it, tag = "PROVIDER", mono = true) }
                            onOpenSubSheet(DetailSheetPayload("Komponen Latar · ${s.appName}", "Services, Receivers & Providers", true, items))
                        }
                    ),
                    DrillItemSpec(
                        key = "appdet_libs",
                        title = "Native Libraries (.so)",
                        subtitle = if (detail.nativeLibs.isNotEmpty()) "Pustaka C/C++/Rust di dalam APK" else "Tidak ada pustaka native (.so) ditemukan",
                        trailingText = if (detail.nativeLibs.isNotEmpty()) "${detail.nativeLibs.size} lib" else "0 lib",
                        enabled = detail.nativeLibs.isNotEmpty(),
                        onClick = {
                            onOpenSubSheet(DetailSheetPayload("Native Libraries · ${s.appName}", "${detail.nativeLibs.size} berkas .so", true, detail.nativeLibs.map { DetailSheetItem(it, mono = true) }))
                        }
                    )
                )
                renderDrillGroup("appdet_comp", "Komponen Internal APK", compItems, "")
            }
        }
    }
}
