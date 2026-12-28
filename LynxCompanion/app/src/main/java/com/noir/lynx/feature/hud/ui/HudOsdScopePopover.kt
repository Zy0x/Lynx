package com.noir.lynx.feature.hud.ui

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.feature.hud.HudApp
import com.noir.lynx.feature.hud.data.HudManualAppEntry
import com.noir.lynx.feature.hud.data.HudOsdOverrideStore
import com.noir.lynx.feature.hud.data.HudPerGameConfig
import com.noir.lynx.feature.hud.data.hudPkgAccentArgb

@Immutable
internal data class ScopeAppItem(
    val packageName: String,
    val label: String,
    val icon: android.graphics.Bitmap? = null
)

/**
 * Full-height spacious overlay rack for selecting Global vs per-app OSD preset (~95% screen height).
 * Replaces the cramped half-height dropdown, adapts to a 2-column grid in Landscape,
 * enforces >= 44dp touch targets, and reads 100% live from `HudAppCatalog` + manual entries.
 */
@Composable
internal fun HudOsdScopePopover(
    selectedScope: String,
    installedApps: List<HudApp>,
    manualApps: List<HudManualAppEntry>,
    overridePackages: Set<String>,
    onSelectScope: (String) -> Unit,
    onResetOverride: (String) -> Unit,
    onAddManualPackage: (String, String) -> Boolean,
    onRefreshApps: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") } // all | custom | global
    var showAddForm by remember { mutableStateOf(false) }
    var addLabel by remember { mutableStateOf("") }
    var addPkg by remember { mutableStateOf("") }
    var addError by remember { mutableStateOf("") }

    val mergedApps = remember(installedApps, manualApps) {
        val map = LinkedHashMap<String, ScopeAppItem>()
        installedApps.forEach { app ->
            map[app.packageName.lowercase()] = ScopeAppItem(app.packageName.lowercase(), app.label, app.icon)
        }
        manualApps.forEach { entry ->
            val key = entry.packageName.lowercase()
            if (key !in map) {
                map[key] = ScopeAppItem(key, entry.label, null)
            }
        }
        map.values.sortedBy { it.label.lowercase() }
    }

    val normalizedQuery = query.trim().lowercase()
    val filteredApps = remember(mergedApps, normalizedQuery, filter, overridePackages) {
        mergedApps.filter { app ->
            val matchQ = normalizedQuery.isEmpty() ||
                app.label.lowercase().contains(normalizedQuery) ||
                app.packageName.contains(normalizedQuery)
            if (!matchQ) return@filter false
            val hasOv = app.packageName in overridePackages
            when (filter) {
                "custom" -> hasOv
                "global" -> !hasOv
                else -> true
            }
        }
    }
    val overrideCount = remember(overridePackages, mergedApps) {
        overridePackages.count { it.isNotBlank() }
    }
    val globalCount = (mergedApps.size - overrideCount).coerceAtLeast(0)
    val showGlobalRow = normalizedQuery.isEmpty() || "global semua bawaan default".contains(normalizedQuery)
    val maybeValidQueryPkg = remember(normalizedQuery) { HudPerGameConfig.normalizePkgKey(normalizedQuery) }
    val queryAlreadyExists = remember(maybeValidQueryPkg, mergedApps) {
        maybeValidQueryPkg != null && mergedApps.any { it.packageName == maybeValidQueryPkg }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        shape = RoundedCornerShape(22.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        shadowElevation = 20.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Preset aplikasi",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                        maxLines = 1
                    )
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = if (overrideCount > 0) "${mergedApps.size} app · $overrideCount khusus" else "${mergedApps.size} app",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        onClick = onRefreshApps,
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surfaceContainer,
                        border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.08f)),
                        modifier = Modifier.size(44.dp).semantics { contentDescription = "Muat ulang daftar aplikasi" }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = colorScheme.onSurface, modifier = Modifier.size(18.dp))
                        }
                    }
                    Surface(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        color = colorScheme.surfaceContainer,
                        border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.08f)),
                        modifier = Modifier.size(44.dp).semantics { contentDescription = "Tutup pemilih aplikasi" }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Close, contentDescription = null, tint = colorScheme.onSurface, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Search + Filter Chips (side-by-side in Landscape!)
            val searchField: @Composable (Modifier) -> Unit = { m ->
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Cari nama atau paket...", fontSize = 11.5.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Hapus pencarian", modifier = Modifier.size(14.dp))
                            }
                        }
                    } else null,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    shape = RoundedCornerShape(11.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colorScheme.primary,
                        unfocusedBorderColor = colorScheme.outlineVariant,
                        focusedContainerColor = colorScheme.surfaceContainerLowest,
                        unfocusedContainerColor = colorScheme.surfaceContainerLowest
                    ),
                    modifier = m.heightIn(min = 44.dp)
                )
            }
            val filterChips: @Composable (Modifier) -> Unit = { m ->
                Row(modifier = m, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    ScopeFilterChip("Semua (${mergedApps.size})", filter == "all", { filter = "all" }, Modifier.weight(1f))
                    ScopeFilterChip("Khusus ($overrideCount)", filter == "custom", { filter = "custom" }, Modifier.weight(1f))
                    ScopeFilterChip("Global ($globalCount)", filter == "global", { filter = "global" }, Modifier.weight(1f))
                }
            }

            if (isLandscape) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    searchField(Modifier.weight(1.1f))
                    filterChips(Modifier.weight(1f))
                }
            } else {
                searchField(Modifier.fillMaxWidth())
                filterChips(Modifier.fillMaxWidth())
            }

            // Global row (pinned above dynamic list when matching query)
            if (showGlobalRow) {
                val isGlobalSel = selectedScope == HudOsdOverrideStore.GLOBAL_SCOPE
                Surface(
                    onClick = { onSelectScope(HudOsdOverrideStore.GLOBAL_SCOPE) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isGlobalSel) colorScheme.surfaceContainer else Color.Transparent,
                    border = if (isGlobalSel) BorderStroke(1.2.dp, colorScheme.primary) else null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Public, contentDescription = null, tint = colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Global (Bawaan)", fontSize = 12.2.sp, fontWeight = FontWeight.Bold, color = colorScheme.onSurface, maxLines = 1)
                            Text("Setelan utama semua aplikasi", fontSize = 10.sp, color = colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        ScopeStatusBadge(
                            text = if (isGlobalSel) "Aktif" else "Utama",
                            style = if (isGlobalSel) "on" else "idle"
                        )
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            }

            // App list (1-col portrait / 2-col landscape) — expands to fill full overlay height!
            if (filteredApps.isEmpty()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 24.dp, horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = when {
                            normalizedQuery.isNotEmpty() -> "Tidak ada hasil untuk \"${query.trim()}\"."
                            filter == "custom" -> "Belum ada aplikasi dengan setelan khusus."
                            else -> "Memuat daftar aplikasi perangkat..."
                        },
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (maybeValidQueryPkg != null && !queryAlreadyExists) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            onClick = {
                                if (onAddManualPackage(maybeValidQueryPkg, maybeValidQueryPkg.substringAfterLast('.'))) {
                                    query = ""
                                    onSelectScope(maybeValidQueryPkg)
                                }
                            },
                            shape = RoundedCornerShape(11.dp),
                            color = colorScheme.primaryContainer,
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, tint = colorScheme.onPrimaryContainer, modifier = Modifier.size(15.dp))
                                Text("Tambah $maybeValidQueryPkg", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colorScheme.onPrimaryContainer)
                            }
                        }
                    }
                }
            } else if (isLandscape) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    items(filteredApps, key = { it.packageName }) { app ->
                        ScopeAppRow(
                            app = app,
                            selected = selectedScope == app.packageName,
                            hasOverride = app.packageName in overridePackages,
                            onSelect = { onSelectScope(app.packageName) },
                            onReset = { onResetOverride(app.packageName) }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    items(filteredApps, key = { it.packageName }) { app ->
                        ScopeAppRow(
                            app = app,
                            selected = selectedScope == app.packageName,
                            hasOverride = app.packageName in overridePackages,
                            onSelect = { onSelectScope(app.packageName) },
                            onReset = { onResetOverride(app.packageName) }
                        )
                    }
                }
            }

            // Optional inline + Paket form
            if (showAddForm) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colorScheme.surfaceContainerLowest,
                    border = BorderStroke(0.8.dp, colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(9.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = addLabel,
                            onValueChange = { addLabel = it },
                            placeholder = { Text("Nama tampilan (opsional)", fontSize = 11.sp) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = addPkg,
                            onValueChange = { addPkg = it; addError = "" },
                            placeholder = { Text("com.vendor.app", fontSize = 11.sp) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (addError.isNotEmpty()) {
                            Text(addError, fontSize = 10.sp, color = Color(0xFFF2B8B5))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { showAddForm = false; addError = "" }) { Text("Batal", fontSize = 11.5.sp) }
                            TextButton(onClick = {
                                val normalized = HudPerGameConfig.normalizePkgKey(addPkg)
                                if (normalized == null) {
                                    addError = "Format paket harus seperti com.vendor.app"
                                } else {
                                    val lbl = addLabel.trim().ifEmpty { normalized.substringAfterLast('.') }
                                    if (onAddManualPackage(normalized, lbl)) {
                                        showAddForm = false
                                        addLabel = ""
                                        addPkg = ""
                                        addError = ""
                                        onSelectScope(normalized)
                                    }
                                }
                            }) { Text("Simpan", fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }

            // Footer
            HorizontalDivider(color = Color.White.copy(alpha = 0.07f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Sumber: PackageManager perangkat",
                    fontSize = 9.8.sp,
                    color = colorScheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    onClick = { showAddForm = !showAddForm; addError = "" },
                    shape = RoundedCornerShape(11.dp),
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.8.dp, colorScheme.primary.copy(alpha = 0.34f)),
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (!showAddForm) Icon(Icons.Rounded.Add, contentDescription = null, tint = colorScheme.primary, modifier = Modifier.size(15.dp))
                        Text(
                            text = if (showAddForm) "Tutup form" else "Paket",
                            fontSize = 11.2.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopeFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(11.dp),
        color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainer,
        border = BorderStroke(0.7.dp, if (selected) colorScheme.primary.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.06f)),
        modifier = modifier.height(44.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(
                text = label,
                fontSize = 10.6.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ScopeAppRow(
    app: ScopeAppItem,
    selected: Boolean,
    hasOverride: Boolean,
    onSelect: () -> Unit,
    onReset: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val accent = remember(app.packageName) { Color(hudPkgAccentArgb(app.packageName)) }
    val initials = remember(app.label) {
        val parts = app.label.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.size > 1) "${parts[0][0]}${parts[1][0]}".uppercase()
        else parts.firstOrNull()?.take(2)?.uppercase() ?: "?"
    }
    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colorScheme.surfaceContainer else Color.Transparent,
        border = if (selected) BorderStroke(1.2.dp, colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            if (app.icon != null) {
                Image(
                    bitmap = app.icon.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(30.dp).clip(RoundedCornerShape(9.dp))
                )
            } else {
                Box(
                    modifier = Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(accent),
                    contentAlignment = Alignment.Center
                ) {
                    Text(initials, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.label,
                    fontSize = 12.2.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = app.packageName,
                    fontSize = 9.6.sp,
                    fontFamily = FontFamily.Monospace,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            ScopeStatusBadge(
                text = if (hasOverride) "Khusus" else "Global",
                style = if (hasOverride) "custom" else if (selected) "on" else "idle"
            )
            if (hasOverride) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable(onClick = onReset)
                        .semantics { contentDescription = "Reset override ${app.label}" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun ScopeStatusBadge(text: String, style: String) {
    val colorScheme = MaterialTheme.colorScheme
    val bg = when (style) {
        "on" -> colorScheme.primary
        "custom" -> colorScheme.primaryContainer
        else -> colorScheme.surfaceContainerHighest
    }
    val fg = when (style) {
        "on" -> colorScheme.onPrimary
        "custom" -> colorScheme.onPrimaryContainer
        else -> colorScheme.onSurfaceVariant
    }
    Surface(shape = CircleShape, color = bg) {
        Text(
            text = text,
            fontSize = 9.2.sp,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            maxLines = 1
        )
    }
}
