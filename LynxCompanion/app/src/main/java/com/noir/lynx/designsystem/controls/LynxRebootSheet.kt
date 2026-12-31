package com.noir.lynx.designsystem.controls

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import com.noir.lynx.feature.settings.ui.SettingsInsetDivider
import com.noir.lynx.feature.settings.ui.settingsSheetCardColor
import com.topjohnwu.superuser.Shell

/**
 * Single Source of Truth for 4-target root reboot actions shared by
 * Flasher & boot partitions and Root modules.
 */
enum class LynxRebootTarget(
    val modeKey: String,
    val cmdArg: String,
    val titleId: String,
    val titleEn: String,
    val subId: String,
    val subEn: String,
    val descId: String,
    val descEn: String,
    val isWarning: Boolean
) {
    NORMAL(
        modeKey = "system",
        cmdArg = "",
        titleId = "Mulai ulang sistem",
        titleEn = "Reboot system",
        subId = "Normal",
        subEn = "Normal",
        descId = "Memulai ulang perangkat ke Android normal untuk menerapkan perubahan.",
        descEn = "Reboots into normal Android to apply pending changes.",
        isWarning = false
    ),
    RECOVERY(
        modeKey = "recovery",
        cmdArg = "recovery",
        titleId = "Recovery",
        titleEn = "Recovery",
        subId = "TWRP / OFox / Bawaan",
        subEn = "TWRP / OFox / Stock",
        descId = "Masuk ke menu pemulihan untuk memulihkan cadangan atau memasang ulang paket.",
        descEn = "Opens recovery to restore backups or flash packages.",
        isWarning = true
    ),
    BOOTLOADER(
        modeKey = "bootloader",
        cmdArg = "bootloader",
        titleId = "Bootloader",
        titleEn = "Bootloader",
        subId = "Partisi boot & kernel",
        subEn = "Early boot & kernel",
        descId = "Mode hardware awal untuk perintah fastboot pada partisi fisik seperti boot, dtbo, dan recovery.",
        descEn = "Early hardware mode for fastboot commands on physical partitions such as boot, dtbo, and recovery.",
        isWarning = false
    ),
    FASTBOOTD(
        modeKey = "fastbootd",
        cmdArg = "fastboot",
        titleId = "Fastbootd (userspace)",
        titleEn = "Fastbootd (userspace)",
        subId = "Partisi dinamis super",
        subEn = "Dynamic super partitions",
        descId = "Mode fastboot di ruang pemulihan untuk partisi dinamis seperti system, vendor, dan product.",
        descEn = "Userspace fastboot mode for dynamic partitions such as system, vendor, and product.",
        isWarning = true
    );

    fun icon(): ImageVector = when (this) {
        NORMAL -> Icons.Rounded.Refresh
        RECOVERY -> Icons.Rounded.Build
        BOOTLOADER -> Icons.Rounded.Usb
        FASTBOOTD -> Icons.Rounded.Memory
    }

    fun accent(primary: Color, warn: Color): Color = if (isWarning) warn else primary

    companion object {
        fun execute(target: LynxRebootTarget): Boolean {
            val cmd = if (target.cmdArg.isBlank()) {
                "sync; svc power reboot 2>/dev/null || reboot"
            } else {
                "sync; svc power reboot ${target.cmdArg} 2>/dev/null || reboot ${target.cmdArg}"
            }
            return runCatching { Shell.cmd(cmd).exec().isSuccess }.getOrDefault(false)
        }
    }
}

@Composable
fun LynxRebootTargetSheet(
    en: Boolean,
    fastbootdSupported: Boolean = true,
    onSelect: (LynxRebootTarget) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sem = LocalLynxSemanticColors.current

    LynxModalBottomSheet(
        title = if (en) "Reboot options" else "Opsi mulai ulang",
        onDismiss = onDismiss
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = settingsSheetCardColor(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                LynxRebootTarget.entries.forEachIndexed { idx, target ->
                    val enabled = target != LynxRebootTarget.FASTBOOTD || fastbootdSupported
                    val accent = if (enabled) target.accent(cs.primary, sem.warn) else cs.onSurfaceVariant.copy(alpha = 0.45f)
                    if (idx > 0) SettingsInsetDivider(startPadding = 52.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .clickable(enabled = enabled) {
                                onDismiss()
                                onSelect(target)
                            }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = target.icon(),
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (en) target.titleEn else target.titleId,
                                color = if (enabled) cs.onSurface else cs.onSurface.copy(alpha = 0.45f),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(1.dp))
                            Text(
                                text = when {
                                    !enabled -> if (en) "Not supported on this device" else "Tidak didukung di perangkat ini"
                                    en -> target.subEn
                                    else -> target.subId
                                },
                                color = cs.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.6f),
                                fontSize = 11.5.sp
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant.copy(alpha = if (enabled) 0.72f else 0.3f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
