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
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizeUiText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
                    val sz = 96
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
    onSelectApp: (AppEntrySummary) -> Unit
) {
    val userCnt = apps.count { !it.isSystem }
    val sysCnt = apps.size - userCnt
    val disCnt = apps.count { !it.isEnabled }
    val effQuery = (if (globalQuery.isNotBlank()) globalQuery else appSearchQuery).trim().lowercase(Locale.US)

    if (globalQuery.isBlank()) {
        item(key = "apps_search_bar") {
            OutlinedTextField(
                value = appSearchQuery,
                onValueChange = onAppSearchChange,
                placeholder = { Text("Cari nama aplikasi atau package name...", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = if (appSearchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { onAppSearchChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = com.noir.lynx.core.locale.localizedUiText("Hapus"), modifier = Modifier.size(18.dp))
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
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val filters = listOf(
                    "Pengguna ($userCnt)" to 0,
                    "Sistem ($sysCnt)" to 1,
                    "Nonaktif ($disCnt)" to 2,
                    "Semua (${apps.size})" to 3
                )
                items(filters.size) { idx ->
                    val (lbl, mode) = filters[idx]
                    FilterChip(
                        selected = filterMode == mode,
                        onClick = { onFilterChange(mode) },
                        label = { Text(lbl, fontSize = 12.sp) }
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
            val passQuery = effQuery.isEmpty() ||
                app.appName.lowercase(Locale.US).contains(effQuery) ||
                app.packageName.lowercase(Locale.US).contains(effQuery)
            passFilter && passQuery
        }
        .let { seq ->
            when (sortMode) {
                1 -> seq.sortedByDescending { it.lastUpdateTime }
                2 -> seq.sortedByDescending { it.apkSizeBytes }
                3 -> seq.sortedByDescending { it.targetSdk }
                else -> seq.sortedBy { it.appName.lowercase(Locale.US) }
            }
        }
        .toList()

    item(key = "apps_hdr") {
        val sortLabels = remember { listOf("A–Z", "Terbaru", "Ukuran", "Target SDK") }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Daftar Aplikasi (${filtered.size})",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            if (globalQuery.isBlank()) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onSortChange((sortMode + 1) % sortLabels.size) }
                ) {
                    Text(
                        text = "Urut: ${sortLabels[sortMode.coerceIn(0, sortLabels.lastIndex)]}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }

    items(filtered.size, key = { i -> "app_${filtered[i].packageName}" }) { i ->
        val app = filtered[i]
        val pos = when {
            filtered.size == 1 -> M3GroupPosition.SINGLE
            i == 0 -> M3GroupPosition.FIRST
            i == filtered.lastIndex -> M3GroupPosition.LAST
            else -> M3GroupPosition.MIDDLE
        }
        val shape = m3RowShape(pos)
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
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                RememberedAppIcon(app.packageName, modifier = Modifier.size(38.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = app.appName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = app.packageName,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = "v${app.versionName} · API ${app.targetSdk} · ${app.primaryAbi} · ${app.apkSizeReadable}"
                    Text(
                        text = meta,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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
    val sdf = remember { SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(s.appName, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Text(s.packageName, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onDismiss) { Text("Tutup") }
            }

            // Quick Actions Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        runCatching {
                            val launch = context.packageManager.getLaunchIntentForPackage(s.packageName)
                            if (launch != null) {
                                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(launch)
                            } else {
                                onCopied("Aplikasi ini tidak memiliki Launcher Activity")
                            }
                        }
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) { Text("Buka", fontSize = 12.sp) }

                FilledTonalButton(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        runCatching {
                            val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:${s.packageName}")
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(i)
                        }
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) { Text("Info OS", fontSize = 12.sp) }

                FilledTonalButton(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        runCatching {
                            val i = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${s.packageName}")).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(i)
                        }
                    },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) { Text("Play Store", fontSize = 12.sp) }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(top = 4.dp, bottom = 32.dp)
            ) {
                val baseEntries = listOf(
                    SpecEntry("Package Name", s.packageName, mono = true),
                    SpecEntry("Versi", "${s.versionName} (Code ${s.versionCode})"),
                    SpecEntry("Target SDK", "API ${s.targetSdk}"),
                    SpecEntry("Min SDK", if (s.minSdk > 0) "API ${s.minSdk}" else "—"),
                    SpecEntry("Arsitektur ABI", s.primaryAbi, mono = true),
                    SpecEntry("Ukuran APK", "${s.apkSizeReadable}${if (s.splitCount > 0) " (+${s.splitCount} split)" else ""}"),
                    SpecEntry("Tipe & Status", "${if (s.isSystem) "System App" else "User App"} · ${if (s.isEnabled) "Aktif" else "Nonaktif"}${if (s.isDebuggable) " · Debuggable" else ""}"),
                    SpecEntry("UID Linux", detail.uid.toString(), mono = true),
                    SpecEntry("Sumber Instalasi", s.installerSource),
                    SpecEntry("Pertama Dipasang", if (s.firstInstallTime > 0) sdf.format(Date(s.firstInstallTime)) else "—"),
                    SpecEntry("Terakhir Diperbarui", if (s.lastUpdateTime > 0) sdf.format(Date(s.lastUpdateTime)) else "—"),
                    SpecEntry("APK Path", detail.sourceDir, mono = true),
                    SpecEntry("Data Directory", detail.dataDir, mono = true)
                )
                renderSpecGroup("appdet_base", "Identitas, SDK & Penyimpanan (Tahan untuk Salin)", baseEntries, "", false, onCopied)

                val certEntries = listOf(
                    SpecEntry("Signing SHA-256", detail.signingSha256, mono = true),
                    SpecEntry("Subject / Issuer", detail.signingIssuer, mono = true),
                    SpecEntry("Masa Berlaku Sertifikat", detail.signingValidity)
                )
                renderSpecGroup("appdet_cert", "Sertifikat Tanda Tangan APK", certEntries, "", false, onCopied)

                item(key = "appdet_comp_hdr") { M3SectionHeader("Izin & Komponen Internal APK") }
                item(key = "appdet_perms") {
                    val totalPerms = detail.permissionsGranted.size + detail.permissionsDenied.size
                    M3DrillDownRow(
                        title = "Izin Aplikasi (Permissions)",
                        subtitle = "${detail.permissionsGranted.size} Diizinkan · ${detail.permissionsDenied.size} Ditolak / Belum",
                        trailingText = "$totalPerms izin",
                        position = M3GroupPosition.FIRST,
                        onClick = {
                            val items = detail.permissionsGranted.map { DetailSheetItem(it.substringAfterLast('.'), it, "GRANTED", mono = true) } +
                                detail.permissionsDenied.map { DetailSheetItem(it.substringAfterLast('.'), it, "DENIED", mono = true) }
                            onOpenSubSheet(DetailSheetPayload("Permissions · ${s.appName}", "$totalPerms izin diminta", true, items))
                        }
                    )
                }
                item(key = "appdet_acts") {
                    M3DrillDownRow(
                        title = "Activities",
                        subtitle = "Layar UI terdaftar di AndroidManifest",
                        trailingText = "${detail.activities.size}",
                        position = M3GroupPosition.MIDDLE,
                        onClick = {
                            onOpenSubSheet(DetailSheetPayload("Activities · ${s.appName}", "${detail.activities.size} activity", true, detail.activities.map { DetailSheetItem(it, mono = true) }))
                        }
                    )
                }
                item(key = "appdet_srvs") {
                    M3DrillDownRow(
                        title = "Services & Receivers",
                        subtitle = "${detail.services.size} Services · ${detail.receivers.size} Broadcast Receivers · ${detail.providers.size} Providers",
                        trailingText = "${detail.services.size + detail.receivers.size + detail.providers.size}",
                        position = M3GroupPosition.MIDDLE,
                        onClick = {
                            val items = detail.services.map { DetailSheetItem(it, tag = "SERVICE", mono = true) } +
                                detail.receivers.map { DetailSheetItem(it, tag = "RECEIVER", mono = true) } +
                                detail.providers.map { DetailSheetItem(it, tag = "PROVIDER", mono = true) }
                            onOpenSubSheet(DetailSheetPayload("Komponen Latar · ${s.appName}", "Services, Receivers & Providers", true, items))
                        }
                    )
                }
                item(key = "appdet_libs") {
                    M3DrillDownRow(
                        title = "Native Libraries (.so)",
                        subtitle = "Pustaka C/C++/Rust di dalam APK",
                        trailingText = "${detail.nativeLibs.size} lib",
                        position = M3GroupPosition.LAST,
                        onClick = {
                            onOpenSubSheet(DetailSheetPayload("Native Libraries · ${s.appName}", "${detail.nativeLibs.size} berkas .so", true, detail.nativeLibs.map { DetailSheetItem(it, mono = true) }))
                        }
                    )
                }
            }
        }
    }
}
