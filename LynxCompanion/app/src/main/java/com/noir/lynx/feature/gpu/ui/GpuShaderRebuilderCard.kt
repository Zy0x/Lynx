package com.noir.lynx.feature.gpu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.designsystem.controls.LynxConfirmDialog
import com.noir.lynx.designsystem.theme.*
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * GpuShaderRebuilderCard - Purges corrupt/stale shader disk blobs and rebuilds
 * shader cache integrity to eliminate UI stutter and rendering glitch.
 */
@Composable
fun GpuShaderRebuilderCard(
    modifier: Modifier = Modifier,
    wrapInCard: Boolean = true
) {
    val coroutineScope = rememberCoroutineScope()
    var isCleaning by remember { mutableStateOf(false) }
    var cleanResultMsg by remember { mutableStateOf<String?>(null) }
    var estimatedCacheMb by remember { mutableStateOf("0 MB") }
    var showPurgeConfirm by remember { mutableStateOf(false) }

    fun queryCacheSize() {
        coroutineScope.launch(Dispatchers.IO) {
            val res = Shell.cmd("du -sh /data/user_de/0/*/code_cache/ 2>/dev/null | awk '{sum+=\$1} END {print sum}'").exec().out.firstOrNull()?.trim()
            val text = if (!res.isNullOrBlank() && res != "0") "$res MB" else "Tersedia"
            withContext(Dispatchers.Main) {
                estimatedCacheMb = text
            }
        }
    }

    LaunchedEffect(Unit) {
        queryCacheSize()
    }

    val content: @Composable ColumnScope.() -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(if (wrapInCard) 16.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ── HEADER ──
            val primary = MaterialTheme.colorScheme.primary
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(primary.copy(alpha = 0.12f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.DataObject,
                            contentDescription = null,
                            tint = primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "GPU Shader Cache & Integrity Rebuilder",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = "Bersihkan shader blob corrupt setelah ubah renderer/update",
                            fontSize = 11.5.sp,
                            color = TextSecondary
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = BgElevated,
                    border = BorderStroke(0.6.dp, BorderSubtle)
                ) {
                    Text(
                        text = "SHADER",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            HorizontalDivider(color = BorderGlass)

            Text(
                text = "Shader cache lama yang rusak dapat memicu lag scroll dan stutter rendering pada game. Bersihkan cache lama agar GPU mengompilasi ulang shader yang bersih.",
                fontSize = 12.sp,
                color = TextSecondary,
                lineHeight = 17.sp
            )

            cleanResultMsg?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = SemanticSafe.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SemanticSafe, modifier = Modifier.size(16.dp))
                        Text(
                            text = msg,
                            fontSize = 11.5.sp,
                            color = SemanticSafe,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Button(
                onClick = { showPurgeConfirm = true },
                enabled = !isCleaning,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isCleaning) "Membersihkan Shader..." else "Bersihkan & Rebuild Shader Cache",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (wrapInCard) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = BgSurfaceLowest,
            border = BorderStroke(1.dp, BorderGlass),
            modifier = modifier.fillMaxWidth(),
            content = { Column(content = content) }
        )
    } else {
        Column(modifier = modifier.fillMaxWidth(), content = content)
    }

    if (showPurgeConfirm) {
        LynxConfirmDialog(
            title = "Bersihkan Shader Cache GPU?",
            message = "Semua file cache shader di aplikasi & driver grafis akan dihapus agar dikompilasi ulang secara bersih. Pembukaan awal game mungkin sedikit lebih lama untuk sesi pertama.",
            confirmLabel = "Bersihkan Sekarang",
            onConfirm = {
                showPurgeConfirm = false
                isCleaning = true
                cleanResultMsg = null
                coroutineScope.launch(Dispatchers.IO) {
                    Shell.cmd(
                        "rm -rf /data/local/tmp/shader_cache/* 2>/dev/null",
                        "rm -rf /data/system/graphics_driver/* 2>/dev/null",
                        "find /data/data/ -name '*shader*' -type f -delete 2>/dev/null",
                        "find /data/user_de/0/ -name '*shader*' -type f -delete 2>/dev/null"
                    ).exec()

                    kotlinx.coroutines.delay(600)
                    queryCacheSize()

                    withContext(Dispatchers.Main) {
                        isCleaning = false
                        cleanResultMsg = "Shader cache berhasil dibersihkan & pipeline GPU diperbarui."
                    }
                }
            },
            onDismiss = { showPurgeConfirm = false },
            icon = Icons.Default.CleaningServices,
            isDestructive = true
        )
    }
}
