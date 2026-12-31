package com.noir.lynx.designsystem.profile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.noir.lynx.designsystem.controls.guardParentPagerSwipe
import androidx.compose.ui.window.DialogProperties
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.theme.*
import com.noir.lynx.profiles.KernelPerformanceProfile
import com.noir.lynx.profiles.KernelProfileCatalog
import com.noir.lynx.profiles.ProfileDomain


@Composable
fun ProfileGrid(
    catalog: KernelProfileCatalog,
    currentProfile: String,
    hasOverrides: Boolean,
    onProfileSelected: (String, Boolean) -> Unit,
    onExtremeConfirmRequired: () -> Unit,
    onProfileSaved: (KernelPerformanceProfile, Boolean, Boolean) -> Unit,
    onProfileDeleted: (String) -> Unit,
    onProfileDuplicated: (String) -> Unit,
    onRestoreBuiltIn: (String) -> Unit,
    gpuPlatform: String = "generic",
    state: com.noir.lynx.data.LynxState = com.noir.lynx.data.LynxState(),
    supportedRefreshRates: List<Int> = emptyList()
) {
    var editing by remember { mutableStateOf<KernelPerformanceProfile?>(null) }
    var creating by remember { mutableStateOf(false) }
    var pendingSelection by remember { mutableStateOf<String?>(null) }
    var pendingExtremeProfile by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<String?>(null) }
    val profiles = catalog.profiles

    val isMtk = gpuPlatform == "mali_ged" || gpuPlatform == "mali_kbase"
    val isQcom = gpuPlatform == "adreno"

    val dynamicScalingTag = when {
        isQcom -> "Dynamic Devfreq"
        isMtk -> "Dynamic DVFS"
        else -> "Dynamic Scaling"
    }
    val perfBoostTag = when {
        isQcom -> "Devfreq Boost"
        isMtk -> "GED Boost"
        else -> "Boost Frekuensi"
    }
    val minPanelHz = supportedRefreshRates.filter { it > 0 }.minOrNull() ?: 60
    val peakClockTag = when {
        isMtk -> "Maks OPP"
        else -> "Maks Clock"
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        profiles.forEach { profile ->
            ProfileCatalogCard(
                profile = profile,
                isSelected = profile.id == currentProfile,
                hasOverrides = hasOverrides,
                isMtk = isMtk,
                dynamicScalingTag = dynamicScalingTag,
                perfBoostTag = perfBoostTag,
                peakClockTag = peakClockTag,
                minPanelHz = minPanelHz,
                onProfileSelected = { clearOverrides -> onProfileSelected(profile.id, clearOverrides) },
                onExtremeConfirmRequired = onExtremeConfirmRequired,
                onPendingExtreme = { pendingExtremeProfile = profile.id },
                onPendingSelection = { pendingSelection = profile.id },
                onEditClick = { editing = profile },
                onDuplicateClick = { onProfileDuplicated(profile.id) },
                onDeleteClick = { pendingDelete = profile.id },
                onRestoreClick = { pendingRestore = profile.id }
            )
        }
        // Action CTA: Create / Save Current Profile (MD3 Tonal Primary Capsule Card)
        Spacer(Modifier.height(4.dp))
        Surface(
            onClick = { creating = true },
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = "Simpan Profil Kustom",
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Compact spacer (outer subscreen pager provides bottom inset padding)
        Spacer(modifier = Modifier.height(8.dp))
    }

    if (creating || editing != null) {
        val source = editing ?: KernelPerformanceProfile(
            id = "profil_baru", name = "Profil Baru", description = "Disimpan dari konfigurasi Lynx",
            baseProfile = catalog.find(currentProfile)?.baseProfile ?: "balance",
            domainProfiles = mapOf(
                ProfileDomain.CPU to (catalog.find(currentProfile)?.domainProfiles?.get(ProfileDomain.CPU) ?: "balance"),
                ProfileDomain.GPU to (catalog.find(currentProfile)?.domainProfiles?.get(ProfileDomain.GPU) ?: "balanced")
            ),
            includedDomains = setOf(ProfileDomain.MEMORY, ProfileDomain.DISPLAY, ProfileDomain.NETWORK, ProfileDomain.AUDIO)
        )
        ProfileEditorDialog(
            source = source,
            currentState = state,
            replacingBuiltIn = source.builtIn,
            allowExistingCustom = editing != null && !source.builtIn,
            onDismiss = { creating = false; editing = null },
            onSave = { profile, replace, replaceCustom -> onProfileSaved(profile, replace, replaceCustom); creating = false; editing = null }
        )
    }

    pendingSelection?.let { selected ->
        Dialog(
            onDismissRequest = { pendingSelection = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .wrapContentHeight()
                    .padding(vertical = 16.dp),
                shape = RoundedCornerShape(22.dp),
                color = BgModalSheet,
                border = BorderStroke(1.dp, BorderGlass),
                shadowElevation = 0.dp
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Tune, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Pengalihan Profil", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Text("Kustomisasi Subsistem Aktif", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text(
                        "Pertahankan kustomisasi subsistem saat mengganti profil global, atau reset semua subsistem mengikuti profil baru?",
                        color = TextSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = { pendingSelection = null },
                            shape = RoundedCornerShape(12.dp),
                            color = BgDeepOled,
                            border = BorderStroke(0.8.dp, BorderGlass),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("Batal", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Surface(
                            onClick = { onProfileSelected(selected, true); pendingSelection = null },
                            shape = RoundedCornerShape(12.dp),
                            color = BgDeepOled,
                            border = BorderStroke(0.8.dp, AccentOrange.copy(alpha = 0.5f)),
                            modifier = Modifier.weight(1.3f).heightIn(min = 48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("Reset Semua", color = AccentOrange, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Surface(
                            onClick = { onProfileSelected(selected, false); pendingSelection = null },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1.3f).heightIn(min = 48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("Pertahankan", color = MaterialTheme.colorScheme.onPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    pendingExtremeProfile?.let { selected ->
        LynxConfirmDialog(
            title = "Profil Acuan Ekstrem",
            message = "Profil ini menggunakan templat acuan Ekstrem dengan pelepasan batas termal. Pastikan perangkat Anda memiliki pendinginan eksternal yang cukup guna mencegah overheat.",
            confirmLabel = "Lanjutkan",
            onConfirm = {
                pendingExtremeProfile = null
                if (hasOverrides) pendingSelection = selected else onProfileSelected(selected, true)
            },
            onDismiss = { pendingExtremeProfile = null },
            icon = Icons.Default.LocalFireDepartment,
            isDestructive = true
        )
    }

    pendingDelete?.let { selected ->
        LynxConfirmDialog(
            title = "Hapus Profil Kustom?",
            message = "Profil kustom ini akan dihapus permanen dari konfigurasi Lynx dan tidak dapat dipulihkan.",
            confirmLabel = "Hapus Permanen",
            onConfirm = {
                onProfileDeleted(selected)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
            icon = Icons.Default.Delete,
            isDestructive = true
        )
    }

    pendingRestore?.let { selected ->
        val restoreTarget = catalog.find(selected)
        val restoreDisplayName = restoreTarget?.let(::displayProfileName) ?: selected
        LynxConfirmDialog(
            title = "Pulihkan Profil Bawaan?",
            message = "Kustomisasi pada $restoreDisplayName akan dihapus dan nilai konfigurasi pabrik Lynx akan dipulihkan secara penuh.",
            confirmLabel = "Pulihkan",
            onConfirm = {
                onRestoreBuiltIn(selected)
                pendingRestore = null
            },
            onDismiss = { pendingRestore = null },
            icon = Icons.Default.RestartAlt,
            accentColor = AccentOrange
        )
    }
}

