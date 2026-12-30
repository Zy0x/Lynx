package com.noir.lynx.feature.hosts.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.core.locale.AppLocale
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.core.storage.LynxStoragePaths
import com.noir.lynx.designsystem.controls.LynxCompactSearchBar
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.designsystem.controls.LynxIndeterminateStrip
import com.noir.lynx.designsystem.controls.LynxPullToRefreshBox
import com.noir.lynx.designsystem.controls.LynxSubscreenTopBar
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.designsystem.theme.LocalLynxThemeDark
import com.noir.lynx.feature.hosts.data.HostsRepository
import com.noir.lynx.feature.hosts.model.HostsBackupFileSummary
import com.noir.lynx.feature.hosts.model.HostsResolveResult
import com.noir.lynx.feature.hosts.model.HostsRuleEntry
import com.noir.lynx.feature.hosts.model.HostsRuleMode
import com.noir.lynx.feature.hosts.model.HostsSourceEntry
import com.noir.lynx.feature.hosts.model.HostsStatusSnapshot
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsControlTrackColor
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HostsManagerSubscreen(
    onBack: () -> Unit,
    onOpenRootModules: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val isDark = LocalLynxThemeDark.current
    val sem = LocalLynxSemanticColors.current
    val en = remember { AppLocale.isEnglish(context) }
    val scope = rememberCoroutineScope()
    val numFmt = remember { NumberFormat.getIntegerInstance(if (en) Locale.US else Locale.forLanguageTag("id-ID")) }

    fun t(id: String, english: String) = if (en) english else id
    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    fun fmtSize(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    var status by remember {
        mutableStateOf(
            HostsRepository.cachedStatus
                ?: HostsStatusSnapshot(false, 0, 0L, 0L, emptyList(), HostsRepository.SYSTEM_HOSTS, true)
        )
    }
    var rules by remember { mutableStateOf(HostsRepository.cachedRules ?: emptyList()) }
    var sources by remember { mutableStateOf(HostsRepository.cachedSourcesState?.first ?: HostsRepository.DEFAULT_SOURCES) }
    var cachedSourceDomains by remember { mutableStateOf(HostsRepository.cachedSourcesState?.second ?: emptySet()) }

    var isLoading by remember { mutableStateOf(HostsRepository.cachedStatus == null) }
    var isRefreshing by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var activeChip by remember { mutableStateOf("all") }

    var showRuleOverlay by remember { mutableStateOf(false) }
    var editingDomain by remember { mutableStateOf<String?>(null) }
    var draftDomain by remember { mutableStateOf("") }
    var draftMode by remember { mutableStateOf(HostsRuleMode.BLOCK) }
    var draftNote by remember { mutableStateOf("") }
    var testingResolve by remember { mutableStateOf(false) }
    var resolveResult by remember { mutableStateOf<HostsResolveResult?>(null) }

    var showSourcesOverlay by remember { mutableStateOf(false) }
    var updatingSources by remember { mutableStateOf(false) }
    var updateCancelled by remember { mutableStateOf(false) }
    var updateFraction by remember { mutableFloatStateOf(0f) }
    var updateLabel by remember { mutableStateOf("") }

    var showBackupsOverlay by remember { mutableStateOf(false) }
    var backups by remember { mutableStateOf<List<HostsBackupFileSummary>>(emptyList()) }

    var confirmPause by remember { mutableStateOf(false) }
    var confirmRestoreDefault by remember { mutableStateOf(false) }
    var confirmDeleteRule by remember { mutableStateOf<HostsRuleEntry?>(null) }
    var confirmRestoreBackup by remember { mutableStateOf<HostsBackupFileSummary?>(null) }
    var confirmDeleteBackup by remember { mutableStateOf<HostsBackupFileSummary?>(null) }

    fun reload(manual: Boolean = false) {
        scope.launch {
            if (manual) isRefreshing = true else isLoading = true
            try {
                status = HostsRepository.inspectStatus()
                rules = HostsRepository.loadCustomRules(context)
                val (loadedSrc, loadedDom) = HostsRepository.loadSourcesState(context)
                sources = loadedSrc
                cachedSourceDomains = loadedDom
            } finally {
                isLoading = false
                isRefreshing = false
            }
        }
    }

    fun reloadBackups() {
        scope.launch { backups = HostsRepository.listBackups() }
    }

    fun openRule(existing: HostsRuleEntry?) {
        editingDomain = existing?.domain
        draftDomain = existing?.domain.orEmpty()
        draftMode = existing?.mode ?: HostsRuleMode.BLOCK
        draftNote = existing?.note.orEmpty()
        resolveResult = null
        showRuleOverlay = true
    }

    fun applyRulesToSystem(nextRules: List<HostsRuleEntry>, enabled: Boolean, baseDomains: Set<String> = cachedSourceDomains) {
        scope.launch {
            val savedOk = HostsRepository.saveCustomRules(context, nextRules)
            if (savedOk) rules = nextRules
            val (content, _) = HostsRepository.buildHostsContent(baseDomains, nextRules, enabled)
            val res = HostsRepository.applyHostsContent(context, content)
            toast(if (en) res.messageEn else res.messageId)
            reload(true)
        }
    }

    LaunchedEffect(Unit) { reload(manual = HostsRepository.cachedStatus != null) }

    BackHandler(enabled = showRuleOverlay || showSourcesOverlay || showBackupsOverlay) {
        when {
            showRuleOverlay -> showRuleOverlay = false
            showSourcesOverlay && !updatingSources -> showSourcesOverlay = false
            showBackupsOverlay -> showBackupsOverlay = false
        }
    }

    val filteredRules by remember(rules, query, activeChip) {
        derivedStateOf {
            val q = query.trim().lowercase(Locale.ROOT)
            rules.filter { r ->
                val chipOk = when (activeChip) {
                    "block" -> r.mode == HostsRuleMode.BLOCK
                    "allow" -> r.mode == HostsRuleMode.ALLOW
                    "custom" -> r.isCustom
                    else -> true
                }
                val qOk = q.isEmpty() || r.domain.contains(q) || r.note.lowercase(Locale.ROOT).contains(q)
                chipOk && qOk
            }
        }
    }

    val headerBg = if (isDark) cs.background else cs.surfaceContainerHigh
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val isBusyRefresh = isLoading || isRefreshing
    val refreshRotation = if (isBusyRefresh) {
        val transition = rememberInfiniteTransition(label = "hostsRefreshSpin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing)),
            label = "hostsRefreshAngle"
        ).value
    } else 0f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) Color.Transparent else cs.surfaceContainerHigh)
            .statusBarsPadding()
    ) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Surface(color = headerBg) {
                Column {
                    LynxSubscreenTopBar(
                        title = t("Pemblokir domain", "Domain blocker"),
                        subtitle = if (status.isEnabled) {
                            "${numFmt.format(status.blockedCount)} ${t("domain", "domains")}"
                        } else {
                            t("Nonaktif", "Inactive")
                        },
                        onBack = onBack,
                        backContentDescription = t("Kembali", "Back"),
                        categoryIcon = Icons.Rounded.Shield,
                        containerColor = headerBg,
                        showDivider = false,
                        actions = {
                            IconButton(
                                onClick = { reload(true) },
                                enabled = !isLoading && !isRefreshing,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    t("Segarkan", "Refresh"),
                                    modifier = Modifier.graphicsLayer { rotationZ = refreshRotation }
                                )
                            }
                        }
                    )

                    Spacer(Modifier.height(10.dp))

                    LynxCompactSearchBar(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = t("Cari domain atau catatan…", "Search domain or note…"),
                        clearContentDescription = t("Hapus", "Clear"),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    Spacer(Modifier.height(8.dp))

                    val chips = listOf(
                        "all" to t("Semua", "All"),
                        "block" to t("Diblokir", "Blocked"),
                        "allow" to t("Diizinkan", "Allowed"),
                        "custom" to t("Kustom", "Custom")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        chips.forEach { (id, label) ->
                            val selected = activeChip == id
                            Surface(
                                onClick = { activeChip = id },
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) cs.primaryContainer else Color.Transparent,
                                border = BorderStroke(0.9.dp, if (selected) cs.primary else cs.outlineVariant),
                                modifier = Modifier.defaultMinSize(minHeight = 38.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                    Text(label, color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LynxIndeterminateStrip(visible = isLoading || isRefreshing)
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.42f), thickness = 0.6.dp)
                }
            }

            LynxPullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { reload(true) },
                enabled = !isLoading,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 132.dp + navBottom),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "status_card") {
                        val hasConflict = status.conflictModules.isNotEmpty()
                        val dotCol = when {
                            !status.isEnabled -> cs.onSurfaceVariant
                            hasConflict -> sem.warn
                            else -> sem.safe
                        }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = cs.surfaceContainer,
                            border = BorderStroke(0.6.dp, cs.outlineVariant.copy(alpha = 0.45f))
                        ) {
                            Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(dotCol))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = when {
                                                !status.isEnabled -> t("Nonaktif (hosts bawaan)", "Inactive (default hosts)")
                                                hasConflict -> t("Aktif · ada konflik modul", "Active · module conflict")
                                                else -> t("Aktif", "Active")
                                            },
                                            fontSize = 13.8.sp, fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${status.targetPath} · ${fmtSize(status.fileSizeBytes)}",
                                            color = cs.onSurfaceVariant,
                                            fontSize = 10.9.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                    Switch(
                                        checked = status.isEnabled,
                                        enabled = status.hasRoot,
                                        onCheckedChange = { want ->
                                            if (!want) {
                                                confirmPause = true
                                            } else if (cachedSourceDomains.isEmpty() && rules.none { it.mode == HostsRuleMode.BLOCK }) {
                                                showSourcesOverlay = true
                                                toast(t("Perbarui sumber daftar atau tambah aturan domain dahulu.", "Update blocklists or add a domain rule first."))
                                            } else {
                                                applyRulesToSystem(rules, enabled = true)
                                            }
                                        }
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                                    HostsStatTile(t("Diblokir", "Blocked"), numFmt.format(status.blockedCount), Modifier.weight(1f))
                                    HostsStatTile(t("Diizinkan", "Allowed"), "${rules.count { it.mode == HostsRuleMode.ALLOW }}", Modifier.weight(1f))
                                    HostsStatTile(
                                        t("Diubah", "Updated"),
                                        if (status.lastModifiedMs > 0L) SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date(status.lastModifiedMs)) else "—",
                                        Modifier.weight(1f)
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    FilledTonalButton(
                                        onClick = { showSourcesOverlay = true },
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 40.dp)
                                    ) { Text(t("Sumber daftar", "Blocklists"), fontSize = 11.6.sp, maxLines = 1) }
                                    FilledTonalButton(
                                        onClick = { showBackupsOverlay = true; reloadBackups() },
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 40.dp)
                                    ) { Text(t("Cadangan", "Backups"), fontSize = 11.6.sp, maxLines = 1) }
                                }
                            }
                        }
                    }

                    item(key = "banner") {
                        if (status.conflictModules.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = sem.warn.copy(alpha = if (isDark) 0.14f else 0.11f),
                                border = BorderStroke(0.7.dp, sem.warn.copy(alpha = 0.35f))
                            ) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Icon(Icons.Rounded.WarningAmber, null, tint = sem.warn, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = t(
                                            "Berkas hosts juga dikelola modul ${status.conflictModules.joinToString(", ")}. Nonaktifkan pembaruan otomatis di modul tersebut sebelum mengubah dari sini.",
                                            "The hosts file is also managed by ${status.conflictModules.joinToString(", ")}. Disable auto-updates there before editing here."
                                        ),
                                        color = sem.warn, fontSize = 11.3.sp, lineHeight = 15.5.sp, modifier = Modifier.weight(1f)
                                    )
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { onOpenRootModules() }
                                            .padding(horizontal = 6.dp)
                                    ) {
                                        Text(
                                            text = t("Modul", "Modules"),
                                            color = sem.warn,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.3.sp
                                        )
                                    }
                                }
                            }
                        } else {
                            Surface(shape = RoundedCornerShape(14.dp), color = settingsControlTrackColor()) {
                                Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Icon(Icons.Rounded.Info, null, tint = cs.primary, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = t(
                                            "Bekerja di tingkat perangkat lewat berkas hosts. Aplikasi dengan DNS terenkripsi sendiri dapat melewatinya.",
                                            "Works at the device hosts level. Apps using their own encrypted DNS may bypass it."
                                        ),
                                        color = cs.onSurfaceVariant, fontSize = 11.3.sp, lineHeight = 15.5.sp
                                    )
                                }
                            }
                        }
                    }

                    item(key = "hdr") {
                        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(t("Aturan kustom", "Custom rules"), color = cs.primary, fontSize = 11.8.sp, fontWeight = FontWeight.Bold)
                            Text("${filteredRules.size}", color = cs.onSurfaceVariant, fontSize = 11.2.sp, fontFamily = FontFamily.Monospace)
                        }
                    }

                    if (!isLoading && filteredRules.isEmpty()) {
                        item(key = "empty") {
                            Surface(shape = RoundedCornerShape(18.dp), color = cs.surfaceContainer) {
                                Text(
                                    text = t(
                                        "Belum ada aturan domain kustom. Tekan tombol Tambah untuk memblokir atau mengecualikan domain tertentu.",
                                        "No custom domain rules yet. Tap Add to block or allow specific domains."
                                    ),
                                    color = cs.onSurfaceVariant, fontSize = 12.2.sp,
                                    modifier = Modifier.fillMaxWidth().padding(22.dp)
                                )
                            }
                        }
                    } else {
                        itemsIndexed(filteredRules, key = { _, r -> r.domain }) { _, rule ->
                            val isBlock = rule.mode == HostsRuleMode.BLOCK
                            val col = if (isBlock) sem.danger else sem.safe
                            Surface(
                                onClick = { openRule(rule) },
                                shape = RoundedCornerShape(15.dp),
                                color = cs.surfaceContainer,
                                border = BorderStroke(0.6.dp, cs.outlineVariant.copy(alpha = 0.4f))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(11.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(col.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(if (isBlock) Icons.Rounded.Block else Icons.Rounded.Check, null, tint = col, modifier = Modifier.size(17.dp))
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(rule.domain, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(rule.note.ifBlank { if (isBlock) t("Diblokir manual", "Blocked manually") else t("Dikecualikan manual", "Allowed manually") }, color = cs.onSurfaceVariant, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Surface(shape = CircleShape, color = col.copy(alpha = 0.14f)) {
                                        Text(
                                            text = if (isBlock) t("Diblokir", "Blocked") else t("Diizinkan", "Allowed"),
                                            color = col, fontSize = 9.8.sp, fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { openRule(null) },
            icon = { Icon(Icons.Rounded.Add, null) },
            text = { Text(t("Tambah", "Add")) },
            containerColor = cs.primary,
            contentColor = cs.onPrimary,
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = 24.dp)
        )
    }

    // Add / Edit Domain Overlay
    if (showRuleOverlay) {
        val valid = ShellEscape.isSafeHostsDomain(draftDomain)
        val isEditing = editingDomain != null
        LynxFullScreenOverlay(
            title = if (isEditing) t("Ubah aturan domain", "Edit domain rule") else t("Tambah aturan domain", "Add domain rule"),
            subtitle = t("Berlaku pada daftar kustom lokal", "Saved in local custom rules"),
            showBackArrow = true,
            onDismiss = { showRuleOverlay = false },
            bottomBar = {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (isEditing) {
                        FilledTonalButton(
                            onClick = {
                                rules.firstOrNull { it.domain == editingDomain }?.let { confirmDeleteRule = it }
                            },
                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = sem.danger.copy(alpha = 0.14f), contentColor = sem.danger),
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                        ) { Text(t("Hapus", "Delete")) }
                    } else {
                        FilledTonalButton(onClick = { showRuleOverlay = false }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) {
                            Text(t("Batal", "Cancel"))
                        }
                    }
                    Button(
                        onClick = {
                            val d = draftDomain.trim().lowercase(Locale.ROOT)
                            if (!ShellEscape.isSafeHostsDomain(d)) return@Button
                            val next = rules.filterNot { it.domain == editingDomain || it.domain == d } +
                                HostsRuleEntry(d, draftMode, draftNote.trim(), isCustom = true)
                            showRuleOverlay = false
                            applyRulesToSystem(next.sortedBy { it.domain }, enabled = status.isEnabled || draftMode == HostsRuleMode.BLOCK)
                        },
                        enabled = valid,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) { Text(if (isEditing) t("Simpan", "Save") else t("Tambahkan", "Add rule")) }
                }
            }
        ) {
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = draftDomain,
                            onValueChange = { draftDomain = it; resolveResult = null },
                            singleLine = true,
                            isError = draftDomain.isNotEmpty() && !valid,
                            label = { Text(t("Nama domain", "Domain name")) },
                            placeholder = { Text("ads.example.com") },
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.6.sp),
                            supportingText = if (draftDomain.isNotEmpty() && !valid) {
                                { Text(t("Masukkan domain valid tanpa http://, spasi, atau garis miring.", "Enter a valid domain without http://, spaces, or slashes.")) }
                            } else null,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            val blkOn = draftMode == HostsRuleMode.BLOCK
                            Surface(
                                onClick = { draftMode = HostsRuleMode.BLOCK },
                                shape = RoundedCornerShape(12.dp),
                                color = if (blkOn) sem.danger.copy(alpha = 0.16f) else settingsControlTrackColor(),
                                border = BorderStroke(1.dp, if (blkOn) sem.danger else cs.outlineVariant),
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(t("Blokir (0.0.0.0)", "Block (0.0.0.0)"), color = if (blkOn) sem.danger else cs.onSurfaceVariant, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                }
                            }
                            val alwOn = draftMode == HostsRuleMode.ALLOW
                            Surface(
                                onClick = { draftMode = HostsRuleMode.ALLOW },
                                shape = RoundedCornerShape(12.dp),
                                color = if (alwOn) sem.safe.copy(alpha = 0.16f) else settingsControlTrackColor(),
                                border = BorderStroke(1.dp, if (alwOn) sem.safe else cs.outlineVariant),
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 46.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(t("Izinkan", "Allow"), color = if (alwOn) sem.safe else cs.onSurfaceVariant, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                }
                            }
                        }
                        OutlinedTextField(
                            value = draftNote,
                            onValueChange = { draftNote = it },
                            singleLine = true,
                            label = { Text(t("Catatan (opsional)", "Note (optional)")) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(t("Uji resolusi domain", "Test domain resolution"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(t("Cek hasil DNS saat ini tanpa menyimpan", "Check live DNS mapping without saving"), color = cs.onSurfaceVariant, fontSize = 11.2.sp)
                            }
                            FilledTonalButton(
                                onClick = {
                                    testingResolve = true
                                    scope.launch {
                                        try {
                                            resolveResult = HostsRepository.testDomainResolution(draftDomain)
                                        } finally {
                                            testingResolve = false
                                        }
                                    }
                                },
                                enabled = valid && !testingResolve,
                                modifier = Modifier.defaultMinSize(minHeight = 40.dp)
                            ) { Text(t("Uji", "Test")) }
                        }
                        LynxIndeterminateStrip(visible = testingResolve)
                        resolveResult?.let { res ->
                            Surface(shape = RoundedCornerShape(10.dp), color = settingsControlTrackColor()) {
                                Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(t("Hasil", "Result"), color = cs.onSurfaceVariant, fontSize = 11.4.sp)
                                    Text(
                                        text = if (en) res.detailEn else res.detailId,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.2.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (res.blocked) sem.danger else sem.safe
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Sources Overlay
    if (showSourcesOverlay) {
        LynxFullScreenOverlay(
            title = t("Sumber daftar", "Blocklist sources"),
            subtitle = t("Pembaruan hanya dijalankan manual", "Updates run only when requested"),
            showBackArrow = !updatingSources,
            onDismiss = { if (!updatingSources) showSourcesOverlay = false },
            bottomBar = {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (updatingSources) {
                        FilledTonalButton(
                            onClick = { updateCancelled = true },
                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = sem.danger.copy(alpha = 0.14f), contentColor = sem.danger),
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                        ) { Text(t("Batal", "Cancel")) }
                    } else {
                        FilledTonalButton(onClick = { showSourcesOverlay = false }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) { Text(t("Tutup", "Close")) }
                        Button(
                            onClick = {
                                if (sources.none { it.enabled }) {
                                    toast(t("Aktifkan minimal satu sumber daftar.", "Enable at least one blocklist source."))
                                    return@Button
                                }
                                updatingSources = true
                                updateCancelled = false
                                updateFraction = 0f
                                scope.launch {
                                    try {
                                        val (domains, counts) = HostsRepository.fetchSources(
                                            sources = sources,
                                            isCancelled = { updateCancelled },
                                            onProgress = { frac, lbl ->
                                                scope.launch { updateFraction = frac; updateLabel = lbl }
                                            }
                                        )
                                        if (!updateCancelled && domains.isNotEmpty()) {
                                            val stamp = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
                                            val updatedSources = sources.map { s ->
                                                val c = counts[s.id]
                                                if (c != null) s.copy(domainCount = c, updatedLabel = stamp) else s
                                            }
                                            sources = updatedSources
                                            cachedSourceDomains = domains
                                            HostsRepository.saveSourcesState(context, updatedSources, domains)
                                            HostsRepository.backupCurrentHosts(context)
                                            applyRulesToSystem(rules, enabled = true, baseDomains = domains)
                                        } else if (updateCancelled) {
                                            toast(t("Pembaruan dibatalkan", "Update cancelled"))
                                        } else {
                                            toast(t("Gagal mengunduh daftar. Periksa koneksi.", "Failed to fetch lists. Check network."))
                                        }
                                    } finally {
                                        updatingSources = false
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                        ) { Text(t("Perbarui sekarang", "Update now")) }
                    }
                }
            }
        ) {
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = RoundedCornerShape(14.dp), color = settingsControlTrackColor()) {
                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Icon(Icons.Rounded.Info, null, tint = cs.primary, modifier = Modifier.size(18.dp))
                        Text(
                            t(
                                "Tidak ada unduhan diam-diam di latar belakang. Tekan Perbarui untuk mengambil daftar aktif terbaru.",
                                "No silent background downloads. Tap Update to fetch the latest enabled lists."
                            ),
                            color = cs.onSurfaceVariant, fontSize = 11.4.sp
                        )
                    }
                }
                if (updatingSources) {
                    Surface(shape = RoundedCornerShape(14.dp), color = settingsSheetCardColor()) {
                        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(updateLabel.ifBlank { t("Mengunduh…", "Downloading…") }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("${(updateFraction * 100).toInt()}%", fontFamily = FontFamily.Monospace, fontSize = 11.4.sp, color = cs.primary)
                            }
                            LinearProgressIndicator(progress = { updateFraction }, modifier = Modifier.fillMaxWidth().clip(CircleShape))
                        }
                    }
                }
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                    Column {
                        sources.forEachIndexed { idx, src ->
                            if (idx > 0) SettingsInsetDivider(startPadding = 14.dp)
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable(enabled = !updatingSources) {
                                    val next = sources.map { if (it.id == src.id) it.copy(enabled = !it.enabled) else it }
                                    sources = next
                                    scope.launch { HostsRepository.saveSourcesState(context, next, domains = null) }
                                }.padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(if (en) src.nameEn else src.nameId, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = if (src.domainCount > 0) "${numFmt.format(src.domainCount)} ${t("domain", "domains")} · ${src.updatedLabel}" else t("Belum diunduh", "Not fetched yet"),
                                        color = cs.onSurfaceVariant, fontSize = 11.sp
                                    )
                                }
                                Switch(checked = src.enabled, onCheckedChange = null, enabled = !updatingSources)
                            }
                        }
                    }
                }
            }
        }
    }

    // Backups Overlay
    if (showBackupsOverlay) {
        LynxFullScreenOverlay(
            title = t("Cadangan hosts", "Hosts backups"),
            subtitle = LynxStoragePaths.displayDir(LynxStoragePaths.SUB_HOSTS),
            showBackArrow = true,
            onDismiss = { showBackupsOverlay = false },
            bottomBar = {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(onClick = { confirmRestoreDefault = true }, modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)) {
                        Text(t("Hosts bawaan", "Default hosts"))
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                val r = HostsRepository.backupCurrentHosts(context)
                                toast(if (en) r.messageEn else r.messageId)
                                if (r.ok) reloadBackups()
                            }
                        },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                    ) { Text(t("Simpan cadangan", "Save backup")) }
                }
            }
        ) {
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${numFmt.format(status.blockedCount)} ${t("domain diblokir", "blocked domains")}", fontWeight = FontWeight.SemiBold, fontSize = 13.4.sp)
                        Text("${rules.size} ${t("aturan kustom", "custom rules")} · ${fmtSize(status.fileSizeBytes)}", color = cs.onSurfaceVariant, fontSize = 11.4.sp)
                    }
                }
                if (backups.isEmpty()) {
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                        Text(t("Belum ada cadangan hosts tersimpan.", "No saved hosts backups yet."), color = cs.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(18.dp))
                    }
                } else {
                    Surface(shape = RoundedCornerShape(16.dp), color = settingsSheetCardColor()) {
                        Column {
                            val fmt = remember { SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.getDefault()) }
                            backups.forEachIndexed { idx, b ->
                                if (idx > 0) SettingsInsetDivider(startPadding = 14.dp)
                                Row(modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(b.name, fontFamily = FontFamily.Monospace, fontSize = 11.2.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${fmt.format(Date(b.lastModifiedMs))} · ${fmtSize(b.sizeBytes)}", fontSize = 10.6.sp, color = cs.onSurfaceVariant)
                                    }
                                    FilledTonalButton(onClick = { confirmRestoreBackup = b }, contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.defaultMinSize(minHeight = 40.dp)) {
                                        Text(t("Pulihkan", "Restore"), fontSize = 11.sp)
                                    }
                                    IconButton(onClick = { HostsRepository.shareBackup(context, b, en) }) { Icon(Icons.Rounded.Share, t("Bagikan", "Share"), modifier = Modifier.size(18.dp)) }
                                    IconButton(onClick = { confirmDeleteBackup = b }) { Icon(Icons.Rounded.DeleteOutline, t("Hapus", "Delete"), tint = sem.danger, modifier = Modifier.size(18.dp)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmPause) {
        LynxConfirmDialog(
            title = t("Jeda pemblokir domain?", "Pause domain blocker?"),
            message = t("Berkas hosts akan dikembalikan ke localhost standar sementara aturan kustom tetap tersimpan.", "Hosts will revert to standard localhost while your custom rules remain saved."),
            confirmLabel = t("Jeda", "Pause"),
            dismissLabel = t("Batal", "Cancel"),
            onConfirm = {
                confirmPause = false
                scope.launch {
                    HostsRepository.backupCurrentHosts(context)
                    val r = HostsRepository.restoreDefaultHosts(context)
                    toast(if (en) r.messageEn else r.messageId)
                    reload(true)
                }
            },
            onDismiss = { confirmPause = false }
        )
    }

    if (confirmRestoreDefault) {
        LynxConfirmDialog(
            title = t("Kembalikan hosts bawaan?", "Restore default hosts?"),
            message = t("Seluruh daftar terblokir pada berkas hosts aktif akan dikosongkan ke standar Android.", "All blocked entries in the active hosts file will be cleared to Android defaults."),
            confirmLabel = t("Kembalikan", "Restore"),
            dismissLabel = t("Batal", "Cancel"),
            isDestructive = true,
            onConfirm = {
                confirmRestoreDefault = false
                showBackupsOverlay = false
                scope.launch {
                    val r = HostsRepository.restoreDefaultHosts(context)
                    toast(if (en) r.messageEn else r.messageId)
                    reload(true)
                }
            },
            onDismiss = { confirmRestoreDefault = false }
        )
    }

    confirmDeleteRule?.let { r ->
        LynxConfirmDialog(
            title = t("Hapus aturan domain?", "Delete domain rule?"),
            message = r.domain,
            confirmLabel = t("Hapus", "Delete"),
            dismissLabel = t("Batal", "Cancel"),
            isDestructive = true,
            onConfirm = {
                confirmDeleteRule = null
                showRuleOverlay = false
                applyRulesToSystem(rules.filterNot { it.domain == r.domain }, enabled = status.isEnabled)
            },
            onDismiss = { confirmDeleteRule = null }
        )
    }

    confirmRestoreBackup?.let { b ->
        LynxConfirmDialog(
            title = t("Pulihkan cadangan hosts?", "Restore hosts backup?"),
            message = b.name,
            confirmLabel = t("Pulihkan", "Restore"),
            dismissLabel = t("Batal", "Cancel"),
            onConfirm = {
                confirmRestoreBackup = null
                showBackupsOverlay = false
                scope.launch {
                    val r = HostsRepository.restoreBackup(context, b)
                    toast(if (en) r.messageEn else r.messageId)
                    reload(true)
                }
            },
            onDismiss = { confirmRestoreBackup = null }
        )
    }

    confirmDeleteBackup?.let { b ->
        LynxConfirmDialog(
            title = t("Hapus cadangan?", "Delete backup?"),
            message = b.name,
            confirmLabel = t("Hapus", "Delete"),
            dismissLabel = t("Batal", "Cancel"),
            isDestructive = true,
            onConfirm = {
                confirmDeleteBackup = null
                scope.launch {
                    HostsRepository.deleteBackup(b.name)
                    reloadBackups()
                }
            },
            onDismiss = { confirmDeleteBackup = null }
        )
    }
}

@Composable
private fun HostsStatTile(label: String, value: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(12.dp), color = settingsControlTrackColor(), modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, color = cs.onSurfaceVariant, fontSize = 10.sp, maxLines = 1)
            Text(value, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, maxLines = 1)
        }
    }
}
