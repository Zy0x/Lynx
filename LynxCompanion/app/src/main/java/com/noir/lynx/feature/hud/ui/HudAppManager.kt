package com.noir.lynx.feature.hud.ui

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import com.noir.lynx.core.locale.localizedUiText
import com.noir.lynx.designsystem.controls.LynxSearchField
import com.noir.lynx.designsystem.controls.LynxSlider
import com.noir.lynx.feature.hud.HudApp
import com.noir.lynx.feature.hud.data.*
import kotlin.math.roundToInt

/**
 * Shared state holder for Dock App Manager across both LazyListScope (Tab Jendela)
 * and Column layout (Sidebar fullscreen drawer).
 */
@Stable
internal class HudAppManagerState(
    val apps: List<HudApp>,
    val selected: List<String>,
    val installedSet: Set<String>,
    val displayedApps: List<HudApp>,
    val visibleApps: List<HudApp>,
    val searchQuery: String,
    val onSearchQueryChange: (String) -> Unit,
    val selectedFilter: Int,
    val onSelectFilter: (Int) -> Unit,
    val editingApp: String?,
    val onEditingAppChange: (String?) -> Unit,
    val visibleLimit: Int,
    val onShowMore: () -> Unit,
    val onCollapseLimit: () -> Unit
)

@Composable
internal fun rememberHudAppManagerState(prefs: HudPreferences): HudAppManagerState {
    val context = LocalContext.current
    val catalog = remember(context) { HudAppCatalog(context) }
    val apps by catalog.apps.collectAsState(initial = emptyList())
    val installedSet = remember(apps) { apps.mapTo(HashSet(apps.size)) { it.packageName } }
    val selected = remember(prefs.dockPackages, installedSet) {
        HudDockPolicy.packages(prefs.dockPackages, installedSet)
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableIntStateOf(0) } // 0 = Semua, 1 = Terpilih, 2 = Lainnya
    var editingApp by remember { mutableStateOf<String?>(null) }
    var visibleLimit by remember(selectedFilter, searchQuery) { mutableIntStateOf(10) }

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

    return remember(
        apps, selected, installedSet, displayedApps, visibleApps,
        searchQuery, selectedFilter, editingApp, visibleLimit
    ) {
        HudAppManagerState(
            apps = apps,
            selected = selected,
            installedSet = installedSet,
            displayedApps = displayedApps,
            visibleApps = visibleApps,
            searchQuery = searchQuery,
            onSearchQueryChange = { searchQuery = it },
            selectedFilter = selectedFilter,
            onSelectFilter = { selectedFilter = it },
            editingApp = editingApp,
            onEditingAppChange = { editingApp = it },
            visibleLimit = visibleLimit,
            onShowMore = { visibleLimit += 25 },
            onCollapseLimit = { visibleLimit = 10 }
        )
    }
}

/** Column variant used by fullscreen Sidebar dock drawer (`HudSidebar`). */
@Composable
internal fun HudAppManager(
    prefs: HudPreferences,
    store: HudPreferencesStore,
    modifier: Modifier = Modifier,
    headerContent: (@Composable () -> Unit)? = null
) {
    val state = rememberHudAppManagerState(prefs)
    val colorScheme = MaterialTheme.colorScheme

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (headerContent != null) {
            headerContent()
        }

        DockHeaderAndFiltersCard(
            state = state,
            prefs = prefs,
            store = store
        )

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            when {
                state.apps.isEmpty() -> DockLoadingPlaceholder()
                state.displayedApps.isEmpty() -> DockEmptyPlaceholder(state.searchQuery)
                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.visibleApps.forEach { app ->
                            key(app.packageName) {
                                DockAppTileWrapper(
                                    app = app,
                                    state = state,
                                    prefs = prefs,
                                    store = store
                                )
                            }
                        }
                        if (state.displayedApps.size > 10) {
                            DockPaginationRow(state = state)
                        }
                    }
                }
            }
        }
    }
}

/** LazyListScope variant for smooth 120Hz item recycling inside Tab `Jendela`. */
internal fun LazyListScope.hudAppManagerItems(
    state: HudAppManagerState,
    prefs: HudPreferences,
    store: HudPreferencesStore
) {
    item(key = "jendela_dock_header") {
        DockHeaderAndFiltersCard(
            state = state,
            prefs = prefs,
            store = store
        )
    }

    when {
        state.apps.isEmpty() -> item(key = "jendela_dock_loading") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                DockLoadingPlaceholder()
            }
        }

        state.displayedApps.isEmpty() -> item(key = "jendela_dock_empty") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                DockEmptyPlaceholder(state.searchQuery)
            }
        }

        else -> {
            items(
                items = state.visibleApps,
                key = { "jendela_app_${it.packageName}" }
            ) { app ->
                DockAppTileWrapper(
                    app = app,
                    state = state,
                    prefs = prefs,
                    store = store
                )
            }

            if (state.displayedApps.size > 10) {
                item(key = "jendela_dock_pagination") {
                    DockPaginationRow(state = state)
                }
            }
        }
    }
}

@Composable
private fun DockHeaderAndFiltersCard(
    state: HudAppManagerState,
    prefs: HudPreferences,
    store: HudPreferencesStore
) {
    val colorScheme = MaterialTheme.colorScheme
    val accent = colorScheme.primary
    val appsByPkg = remember(state.apps) { state.apps.associateBy { it.packageName } }
    val selectedApps = remember(state.selected, appsByPkg) { state.selected.mapNotNull(appsByPkg::get) }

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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Apps,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Aplikasi Dock",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (prefs.dockPackages != null) {
                        Surface(
                            onClick = { store.resetDockPackages() },
                            shape = CircleShape,
                            color = colorScheme.surfaceContainerHigh,
                            border = BorderStroke(0.7.dp, colorScheme.outlineVariant.copy(alpha = 0.7f)),
                            modifier = Modifier.heightIn(min = 44.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = localizedUiText("Reset Dock"),
                                    tint = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Reset",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "${state.selected.size} dipilih",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Live Dock Preview Strip (mirrors active order in HUD Sidebar)
            if (selectedApps.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colorScheme.surfaceContainerHigh.copy(alpha = 0.7f))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    selectedApps.forEachIndexed { idx, app ->
                        Surface(
                            onClick = {
                                state.onEditingAppChange(
                                    if (state.editingApp == app.packageName) null else app.packageName
                                )
                            },
                            shape = CircleShape,
                            color = if (state.editingApp == app.packageName)
                                colorScheme.primaryContainer
                            else
                                colorScheme.surfaceContainer,
                            border = BorderStroke(
                                0.8.dp,
                                if (state.editingApp == app.packageName) accent else colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 5.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = accent
                                )
                                Image(
                                    bitmap = app.icon.asImageBitmap(),
                                    contentDescription = app.label,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                )
                                Text(
                                    text = app.label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 84.dp)
                                )
                            }
                        }
                    }
                }
            }

            LynxSearchField(
                value = state.searchQuery,
                onValueChange = state.onSearchQueryChange,
                placeholder = "Cari nama aplikasi atau package...",
                accentColor = accent
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val filterOptions = listOf(
                    Triple(0, "Semua", state.apps.size),
                    Triple(1, "Terpilih", state.selected.size),
                    Triple(2, "Lainnya", (state.apps.size - state.selected.size).coerceAtLeast(0))
                )

                filterOptions.forEach { (filterId, label, count) ->
                    val isFilterActive = state.selectedFilter == filterId
                    Surface(
                        onClick = { state.onSelectFilter(filterId) },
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
}

@Composable
private fun DockAppTileWrapper(
    app: HudApp,
    state: HudAppManagerState,
    prefs: HudPreferences,
    store: HudPreferencesStore
) {
    val isChosen = app.packageName in state.selected
    val isEditing = state.editingApp == app.packageName
    val idx = state.selected.indexOf(app.packageName)

    AppItemBentoTile(
        app = app,
        isChosen = isChosen,
        isEditing = isEditing,
        customSize = prefs.appSizes[app.packageName],
        onToggleChosen = { enable ->
            store.setDockPackages(
                HudDockPolicy.toggle(prefs.dockPackages, state.installedSet, app.packageName, enable)
            )
        },
        onToggleEditing = {
            state.onEditingAppChange(if (isEditing) null else app.packageName)
        },
        onMoveUp = {
            store.setDockPackages(
                HudDockPolicy.move(prefs.dockPackages, state.installedSet, app.packageName, delta = -1)
            )
        },
        onMoveDown = {
            store.setDockPackages(
                HudDockPolicy.move(prefs.dockPackages, state.installedSet, app.packageName, delta = +1)
            )
        },
        canMoveUp = idx > 0,
        canMoveDown = idx in 0 until state.selected.lastIndex,
        onCustomSizeChange = { w, h ->
            store.setAppSize(app.packageName, HudAppSize(w, h))
        },
        onClearCustomSize = {
            store.setAppSize(app.packageName, null)
        },
        defaultWidth = prefs.floatingWidthPct,
        defaultHeight = prefs.floatingHeightPct,
        isSystemFreeform = prefs.floatingEngine == "system_freeform"
    )
}

@Composable
private fun DockLoadingPlaceholder() {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(
                color = colorScheme.primary,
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
}

@Composable
private fun DockEmptyPlaceholder(searchQuery: String) {
    val colorScheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(128.dp),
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
}

@Composable
private fun DockPaginationRow(state: HudAppManagerState) {
    val remaining = (state.displayedApps.size - state.visibleLimit).coerceAtLeast(0)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (remaining > 0) {
            FilledTonalButton(
                onClick = state.onShowMore,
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
        if (state.visibleLimit > 10) {
            OutlinedButton(
                onClick = state.onCollapseLimit,
                shape = CircleShape,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Ringkas", fontSize = 12.sp)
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
    defaultHeight: Int,
    isSystemFreeform: Boolean = false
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
                        contentDescription = localizedUiText("Pengaturan ukuran aplikasi"),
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
                                    Icon(Icons.Default.ArrowUpward, contentDescription = localizedUiText("Naik"), modifier = Modifier.size(14.dp))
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
                                    Icon(Icons.Default.ArrowDownward, contentDescription = localizedUiText("Turun"), modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Turun", fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    if (isSystemFreeform) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Freeform ROM mengabaikan lebar/tinggi khusus aplikasi. Gunakan Lynx Virtual bila ingin ukuran kustom.",
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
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
