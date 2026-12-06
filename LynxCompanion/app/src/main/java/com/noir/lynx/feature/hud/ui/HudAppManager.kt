package com.noir.lynx.feature.hud.ui

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.controls.LynxSlider
import com.noir.lynx.feature.hud.HudApp
import com.noir.lynx.feature.hud.data.*
import kotlin.math.roundToInt

/**
 * Dock App Manager (Tab Jendela):
 * Renders directly in the parent LazyColumn flow (paginated batching) with LynxSearchField,
 * CircleShape filter chips, and zero nested LazyColumn scroll conflicts.
 */
@Composable
internal fun HudAppManager(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    modifier: Modifier = Modifier,
    headerContent: (@Composable () -> Unit)? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val accent = colorScheme.primary
    val context = LocalContext.current
    val catalog = remember(context) { HudAppCatalog(context) }
    val apps by catalog.apps.collectAsState(initial = emptyList())
    val selected = HudDockPolicy.packages(prefs.dockPackages, apps.map { it.packageName }.toSet())
    val saved = prefs.dockPackages ?: selected

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableIntStateOf(0) } // 0 = Semua, 1 = Terpilih, 2 = Lainnya
    var editingApp by remember { mutableStateOf<String?>(null) }
    var visibleLimit by remember(selectedFilter, searchQuery) { mutableIntStateOf(10) }

    // Pre-order: selected apps first, then alphabetical unselected apps
    val orderedApps = remember(apps, selected) {
        val byPackage = apps.associateBy { it.packageName }
        selected.mapNotNull(byPackage::get) + apps.filter { it.packageName !in selected }
    }

    val displayedApps = remember(orderedApps, searchQuery, selectedFilter, selected) {
        val query = searchQuery.trim().lowercase()
        orderedApps.filter { app ->
            val matchesSearch = query.isEmpty() ||
                app.label.lowercase().contains(query) ||
                app.packageName.lowercase().contains(query)
            val matchesFilter = when (selectedFilter) {
                1 -> app.packageName in selected
                2 -> app.packageName !in selected
                else -> true
            }
            matchesSearch && matchesFilter
        }
    }

    val visibleApps = remember(displayedApps, visibleLimit) {
        displayedApps.take(visibleLimit)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (headerContent != null) {
            headerContent()
        }

        // 1. Header, Search Bar, and Filter Chips
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Apps,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Aplikasi Dock Terpilih",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "${selected.size} dipilih",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                }

                LynxSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Cari nama aplikasi atau package...",
                    accentColor = accent
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val filterOptions = listOf(
                        Triple(0, "Semua", apps.size),
                        Triple(1, "Terpilih", selected.size),
                        Triple(2, "Lainnya", (apps.size - selected.size).coerceAtLeast(0))
                    )

                    filterOptions.forEach { (filterId, label, count) ->
                        val isFilterActive = selectedFilter == filterId
                        Surface(
                            onClick = { selectedFilter = filterId },
                            shape = CircleShape,
                            color = if (isFilterActive) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
                            border = BorderStroke(
                                0.7.dp,
                                if (isFilterActive) accent else colorScheme.outlineVariant.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isFilterActive) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isFilterActive) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant
                                )
                                if (count > 0) {
                                    Text(
                                        text = "$count",
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (isFilterActive) accent else colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Flat Paginated App List (Zero Nested Scroll!)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (apps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            color = accent,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "Memindai aplikasi terpasang...",
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (displayedApps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SearchOff,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(26.dp)
                        )
                        Text(
                            text = if (searchQuery.isNotEmpty())
                                "Tidak ada aplikasi \"$searchQuery\""
                            else
                                "Tidak ada aplikasi di filter ini",
                            fontSize = 11.5.sp,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    visibleApps.forEach { app ->
                        key(app.packageName) {
                            val isChosen = app.packageName in selected
                            val isEditing = editingApp == app.packageName
                            val customSize = prefs.appSizes[app.packageName]

                            AppItemBentoTile(
                                app = app,
                                isChosen = isChosen,
                                isEditing = isEditing,
                                customSize = customSize,
                                onToggleChosen = { enable ->
                                    store.setDockPackages(
                                        saved.toMutableList().apply {
                                            if (enable && app.packageName !in this) add(app.packageName)
                                            else if (!enable) remove(app.packageName)
                                        }
                                    )
                                },
                                onToggleEditing = {
                                    editingApp = if (isEditing) null else app.packageName
                                },
                                onMoveUp = {
                                    val idx = selected.indexOf(app.packageName)
                                    if (idx > 0) {
                                        val next = saved.toMutableList()
                                        val from = next.indexOf(app.packageName)
                                        val to = next.indexOf(selected[idx - 1])
                                        java.util.Collections.swap(next, from, to)
                                        store.setDockPackages(next)
                                    }
                                },
                                onMoveDown = {
                                    val idx = selected.indexOf(app.packageName)
                                    if (idx in 0 until selected.lastIndex) {
                                        val next = saved.toMutableList()
                                        val from = next.indexOf(app.packageName)
                                        val to = next.indexOf(selected[idx + 1])
                                        java.util.Collections.swap(next, from, to)
                                        store.setDockPackages(next)
                                    }
                                },
                                canMoveUp = selected.indexOf(app.packageName) > 0,
                                canMoveDown = selected.indexOf(app.packageName) in 0 until selected.lastIndex,
                                onCustomSizeChange = { w, h ->
                                    store.setAppSize(app.packageName, HudAppSize(w, h))
                                },
                                onClearCustomSize = {
                                    store.setAppSize(app.packageName, null)
                                },
                                defaultWidth = prefs.floatingWidthPct,
                                defaultHeight = prefs.floatingHeightPct
                            )
                        }
                    }

                    // Show More / Collapse Pagination Controls
                    if (displayedApps.size > 10) {
                        val remaining = (displayedApps.size - visibleLimit).coerceAtLeast(0)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (remaining > 0) {
                                FilledTonalButton(
                                    onClick = { visibleLimit += 25 },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text(
                                        text = "Tampilkan Lebih Banyak ($remaining tersisa)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (visibleLimit > 10) {
                                OutlinedButton(
                                    onClick = { visibleLimit = 10 },
                                    shape = CircleShape,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Ringkas", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppItemBentoTile(
    app: HudApp,
    isChosen: Boolean,
    isEditing: Boolean,
    customSize: HudAppSize?,
    onToggleChosen: (Boolean) -> Unit,
    onToggleEditing: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onCustomSizeChange: (Int, Int) -> Unit,
    onClearCustomSize: () -> Unit,
    defaultWidth: Int,
    defaultHeight: Int
) {
    val colorScheme = MaterialTheme.colorScheme
    val accent = colorScheme.primary

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isChosen) colorScheme.primaryContainer.copy(alpha = 0.42f) else colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            if (isChosen) 1.dp else 0.7.dp,
            if (isChosen) accent.copy(alpha = 0.55f) else colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = isChosen,
                            role = Role.Checkbox,
                            onValueChange = onToggleChosen
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Checkbox(
                        checked = isChosen,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(
                            checkedColor = accent,
                            checkmarkColor = colorScheme.onPrimary,
                            uncheckedColor = colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                        )
                    )

                    Image(
                        bitmap = app.icon.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = app.label,
                                fontSize = 12.5.sp,
                                fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                color = if (isChosen) colorScheme.onSurface else colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (customSize != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "${customSize.width}×${customSize.height}%",
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = app.packageName,
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onToggleEditing,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (isEditing) Icons.Default.Close else Icons.Default.Tune,
                        contentDescription = com.noir.lynx.core.locale.localizedUiText("Pengaturan ukuran aplikasi"),
                        tint = if (isEditing) accent else colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = isEditing,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colorScheme.surfaceContainer)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.6f), thickness = 0.6.dp)

                    if (isChosen) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Urutan di Dock",
                                fontSize = 11.5.sp,
                                color = colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilledTonalButton(
                                    onClick = onMoveUp,
                                    enabled = canMoveUp,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 44.dp)
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = com.noir.lynx.core.locale.localizedUiText("Naik"), modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Naik", fontSize = 11.sp)
                                }

                                FilledTonalButton(
                                    onClick = onMoveDown,
                                    enabled = canMoveDown,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 44.dp)
                                ) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = com.noir.lynx.core.locale.localizedUiText("Turun"), modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Turun", fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    val hasCustomSize = customSize != null
                    val curWidth = customSize?.width ?: defaultWidth
                    val curHeight = customSize?.height ?: defaultHeight

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Ukuran Khusus Aplikasi Ini",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onSurface
                        )
                        Switch(
                            checked = hasCustomSize,
                            onCheckedChange = { enable ->
                                if (enable) onCustomSizeChange(curWidth, curHeight)
                                else onClearCustomSize()
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colorScheme.onPrimary,
                                checkedTrackColor = accent,
                                uncheckedThumbColor = colorScheme.onSurfaceVariant,
                                uncheckedTrackColor = colorScheme.surfaceContainerHighest,
                                uncheckedBorderColor = colorScheme.outline
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }

                    if (hasCustomSize) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LynxSlider(
                                label = "Lebar Jendela",
                                value = curWidth.toFloat(),
                                onValueChange = { onCustomSizeChange(it.roundToInt(), curHeight) },
                                valueRange = 35f..95f,
                                displayValue = "$curWidth%",
                                formatDisplay = { "${it.roundToInt()}%" },
                                accentColor = accent
                            )
                            LynxSlider(
                                label = "Tinggi Jendela",
                                value = curHeight.toFloat(),
                                onValueChange = { onCustomSizeChange(curWidth, it.roundToInt()) },
                                valueRange = 35f..90f,
                                displayValue = "$curHeight%",
                                formatDisplay = { "${it.roundToInt()}%" },
                                accentColor = accent
                            )
                        }
                    }
                }
            }
        }
    }
}
