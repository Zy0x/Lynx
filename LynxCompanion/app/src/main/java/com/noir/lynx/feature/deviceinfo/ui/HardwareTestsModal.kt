package com.noir.lynx.feature.deviceinfo.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.KeyEvent
import android.view.Surface
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.*
import com.noir.lynx.core.locale.LynxText as Text
import com.noir.lynx.core.locale.localizedUiText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.noir.lynx.designsystem.theme.LocalLynxSemanticColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class HardwareTestType {
    DEAD_PIXEL,
    MULTI_TOUCH,
    TOUCH_RATE_HZ,
    HAPTIC_SPEAKER,
    MIC_EARPIECE_KEYS,
    COMPASS_LEVEL,
    STORAGE_BENCH,
    GNSS_SATELLITES
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun currentDisplayRotation(context: Context): Int {
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.display?.rotation
        } else {
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.rotation
        }
    }.getOrNull() ?: Surface.ROTATION_0
}

@Composable
private fun rememberIsResumedForeground(): Boolean {
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var resumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> resumed = true
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> resumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return resumed
}

@Composable
fun DeadPixelTestDialog(onDismiss: () -> Unit) {
    val swatches = remember {
        listOf(
            "Merah (Red)" to Color(0xFFFF0000),
            "Hijau (Green)" to Color(0xFF00FF00),
            "Biru (Blue)" to Color(0xFF0000FF),
            "Putih (White)" to Color(0xFFFFFFFF),
            "Hitam (OLED Black)" to Color(0xFF000000),
            "Abu-abu 50% (Uniformity)" to Color(0xFF808080),
            "Gradien Pelangi" to Color.Transparent
        )
    }
    var index by remember { mutableIntStateOf(0) }
    var showHint by remember { mutableStateOf(true) }
    val (label, color) = swatches[index]

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val view = LocalView.current
        val context = LocalContext.current
        DisposableEffect(view, context) {
            val targetWindow = (view.parent as? DialogWindowProvider)?.window ?: context.findActivity()?.window
            val wasKeepOn = targetWindow?.let {
                (it.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
            } ?: false
            targetWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val insetsController = targetWindow?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
            insetsController?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            onDispose {
                insetsController?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                if (!wasKeepOn) {
                    targetWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (index == swatches.lastIndex) {
                        Modifier.background(
                            Brush.verticalGradient(
                                listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta)
                            )
                        )
                    } else {
                        Modifier.background(color)
                    }
                )
                .clickable {
                    showHint = false
                    index = (index + 1) % swatches.size
                }
        ) {
            AnimatedVisibility(
                visible = showHint,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .displayCutoutPadding()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(top = 16.dp, start = 16.dp, end = 68.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = "$label · Ketuk layar untuk ganti warna (${index + 1}/${swatches.size}). Petunjuk akan tersembunyi setelah ketukan pertama.",
                        color = Color.White,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            // Always-accessible 48.dp close target
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .displayCutoutPadding()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(top = 12.dp, end = 12.dp)
                    .size(48.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f))
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = localizedUiText("Tutup"),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun KeepScreenOnInDialog() {
    val view = LocalView.current
    val context = LocalContext.current
    DisposableEffect(view, context) {
        val targetWindow = (view.parent as? DialogWindowProvider)?.window ?: context.findActivity()?.window
        val wasKeepOn = targetWindow?.let {
            (it.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        } ?: false
        targetWindow?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            if (!wasKeepOn) {
                targetWindow?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MultiTouchTestDialog(onDismiss: () -> Unit) {
    val activePointers = remember { mutableStateMapOf<Long, Offset>() }
    var maxSimultaneous by remember { mutableIntStateOf(0) }
    val isLightTheme = MaterialTheme.colorScheme.surfaceContainerLowest.luminance() > 0.5f
    val palette = remember(isLightTheme) {
        if (isLightTheme) {
            listOf(
                Color(0xFF0284C7), Color(0xFF15803D), Color(0xFFB45309),
                Color(0xFFBE185D), Color(0xFF6D28D9), Color(0xFFBE123C),
                Color(0xFF0F766E), Color(0xFFC2410C), Color(0xFFA21CAF), Color(0xFF1D4ED8)
            )
        } else {
            listOf(
                Color(0xFF38BDF8), Color(0xFF4ADE80), Color(0xFFFBBF24),
                Color(0xFFF472B6), Color(0xFFA78BFA), Color(0xFFFB7185),
                Color(0xFF2DD4BF), Color(0xFFF97316), Color(0xFFE879F9), Color(0xFF60A5FA)
            )
        }
    }
    val density = LocalDensity.current
    val outerRadiusPx = remember(density) { with(density) { 32.dp.toPx() } }
    val innerRadiusPx = remember(density) { with(density) { 4.dp.toPx() } }
    val strokePx = remember(density) { with(density) { 2.dp.toPx() } }
    val guideStrokePx = remember(density) { with(density) { 1.dp.toPx() } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        KeepScreenOnInDialog()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            activePointers.clear()
                            event.changes.forEach { ch ->
                                if (ch.pressed) {
                                    activePointers[ch.id.value] = ch.position
                                }
                            }
                            if (activePointers.size > maxSimultaneous) {
                                maxSimultaneous = activePointers.size
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                activePointers.forEach { (pointerId, pos) ->
                    val colorIdx = (((pointerId % palette.size) + palette.size) % palette.size).toInt()
                    val col = palette[colorIdx]
                    drawLine(col.copy(alpha = 0.35f), Offset(0f, pos.y), Offset(size.width, pos.y), strokeWidth = guideStrokePx)
                    drawLine(col.copy(alpha = 0.35f), Offset(pos.x, 0f), Offset(pos.x, size.height), strokeWidth = guideStrokePx)
                    drawCircle(col.copy(alpha = 0.24f), radius = outerRadiusPx, center = pos)
                    drawCircle(col, radius = outerRadiusPx, center = pos, style = Stroke(width = strokePx))
                    drawCircle(col, radius = innerRadiusPx, center = pos)
                }
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .displayCutoutPadding()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Multi-Touch Tester",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Aktif: ${activePointers.size} jari · Rekor Maks: $maxSimultaneous jari",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Tutup", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Tempelkan beberapa jari sekaligus di layar. Warna terkunci per jari agar tidak berpindah saat satu jari diangkat.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        if (maxSimultaneous > 0) {
                            FilledTonalButton(
                                onClick = { maxSimultaneous = 0 },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Reset Maks", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            if (activePointers.isNotEmpty()) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .displayCutoutPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
                ) {
                    FlowRow(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        activePointers.entries.sortedBy { it.key }.forEach { (id, p) ->
                            val colorIdx = (((id % palette.size) + palette.size) % palette.size).toInt()
                            Text(
                                text = "ID$id(${p.x.roundToInt()},${p.y.roundToInt()})",
                                color = palette[colorIdx],
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HapticAudioTestSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalLynxSemanticColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var playingChannel by remember { mutableStateOf<String?>(null) }
    var audioError by remember { mutableStateOf<String?>(null) }
    var playJob by remember { mutableStateOf<Job?>(null) }

    val am = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    var isMediaMuted by remember {
        mutableStateOf((am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 1) == 0)
    }

    DisposableEffect(context, am) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                isMediaMuted = (am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 1) == 0
            }
        }
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
        }
        onDispose {
            playJob?.cancel()
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    val isHapticFg = rememberIsResumedForeground()
    LaunchedEffect(isHapticFg) {
        if (!isHapticFg) {
            playJob?.cancel()
            playJob = null
            playingChannel = null
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            playJob?.cancel()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Tes Haptic & Speaker", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Uji motor getar & kanal audio kiri/kanan (440 Hz)",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = {
                        playJob?.cancel()
                        onDismiss()
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Tutup") }
            }

            Text("Motor Getar / Haptic", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    onClick = { triggerVibration(context, longArrayOf(0, 80)) }
                ) {
                    Icon(Icons.Default.Vibration, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Tunggal", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    onClick = { triggerVibration(context, longArrayOf(0, 70, 90, 70)) }
                ) {
                    Text("Ganda", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    onClick = { triggerVibration(context, longArrayOf(0, 260)) }
                ) {
                    Text("Panjang", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }

            Text("Speaker Stereo / Mono (440 Hz · 1 dtk)", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            if (isMediaMuted) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = semantic.warnContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Volume media sedang 0 (bisu). Naikkan volume agar nada uji terdengar.",
                        fontSize = 12.sp,
                        color = semantic.onWarnContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
            val currentAudioError = audioError
            if (!currentAudioError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = currentAudioError,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Kiri" to 0, "Stereo" to 1, "Kanan" to 2).forEach { (label, mode) ->
                    val busy = playingChannel != null
                    FilledTonalButton(
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        enabled = !busy,
                        onClick = {
                            audioError = null
                            playingChannel = label
                            playJob = scope.launch {
                                try {
                                    playTestTone(mode)
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (e: Throwable) {
                                    audioError = "Gagal memutar nada uji: ${e.message ?: e.javaClass.simpleName}"
                                } finally {
                                    playingChannel = null
                                }
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (playingChannel == label) "..." else label,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

private fun triggerVibration(context: Context, pattern: LongArray) {
    runCatching {
        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vib == null || !vib.hasVibrator()) {
            android.widget.Toast.makeText(context, com.noir.lynx.core.locale.localizeUiText(context, "Motor getar tidak tersedia di perangkat ini."), android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vib.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(pattern, -1)
        }
    }
}

private suspend fun playTestTone(channelMode: Int) {
    val sampleRate = 44100
    val durationSec = 1.0
    val numFrames = (sampleRate * durationSec).toInt()
    val pcm = withContext(Dispatchers.Default) {
        ShortArray(numFrames * 2).also { arr ->
            val freq = 440.0
            for (i in 0 until numFrames) {
                val env = when {
                    i < 1000 -> i / 1000.0
                    i > numFrames - 1000 -> (numFrames - i) / 1000.0
                    else -> 1.0
                }
                val sample = (sin(2.0 * PI * freq * i / sampleRate) * 14000.0 * env).toInt().toShort()
                arr[i * 2] = if (channelMode == 0 || channelMode == 1) sample else 0
                arr[i * 2 + 1] = if (channelMode == 2 || channelMode == 1) sample else 0
            }
        }
    }
    val minBuf = AudioTrack.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_OUT_STEREO,
        AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(pcm.size * 2)
    val track = withContext(Dispatchers.IO) {
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
    }
    if (track.state != AudioTrack.STATE_INITIALIZED) {
        runCatching { track.release() }
        throw IllegalStateException("AudioTrack gagal diinisialisasi")
    }
    try {
        track.write(pcm, 0, pcm.size)
        track.play()
        delay(1050L)
    } finally {
        runCatching { track.stop() }
        runCatching { track.release() }
    }
}

private fun interpretStorageSpeed(writeVal: Double?, readVal: Double?): String {
    val r = readVal ?: return ""
    val tier = when {
        r >= 2500.0 -> "Kelas UFS 4.0 (Flagship sangat cepat)"
        r >= 1400.0 -> "Kelas UFS 3.0 / 3.1 (Sangat cepat)"
        r >= 600.0 -> "Kelas UFS 2.1 / 2.2 (Cepat)"
        r >= 200.0 -> "Kelas eMMC 5.1 atas / UFS awal (Cukup)"
        else -> "Kelas eMMC dasar atau cache terbatas (Standar)"
    }
    val wNote = if (writeVal != null && writeVal < 120.0) " · Tulis agak lambat (mungkin penyimpanan hampir penuh)." else ""
    return "Estimasi performa baca: $tier$wNote\n(Hasil baca dapat dibantu cache OS karena uji tidak mengosongkan RAM global sistem.)"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageSpeedTestSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var running by remember { mutableStateOf(false) }
    var benchJob by remember { mutableStateOf<Job?>(null) }
    var phase by remember { mutableStateOf("Siap menguji 32 MB Sequential Write & Read dengan pola data acak di folder cache aplikasi.") }
    var writeMbps by remember { mutableStateOf("—") }
    var readMbps by remember { mutableStateOf("—") }
    var interpretation by remember { mutableStateOf("") }

    val isStorageFg = rememberIsResumedForeground()
    LaunchedEffect(isStorageFg) {
        if (!isStorageFg && running) {
            benchJob?.cancel()
            benchJob = null
            running = false
            phase = "Pengujian dihentikan karena aplikasi masuk latar belakang."
        }
    }

    DisposableEffect(Unit) {
        onDispose { benchJob?.cancel() }
    }

    ModalBottomSheet(
        onDismissRequest = {
            benchJob?.cancel()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Storage Quick Speed Test", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("32 MB data acak (aman untuk sistem)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(
                    onClick = {
                        benchJob?.cancel()
                        onDismiss()
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Tutup") }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Sequential Write", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            writeMbps,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Sequential Read", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            readMbps,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (running) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(phase, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (interpretation.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = interpretation,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (running) {
                    OutlinedButton(
                        onClick = { benchJob?.cancel() },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Batal")
                    }
                } else {
                    Button(
                        onClick = {
                            running = true
                            writeMbps = "..."
                            val freeBytes = runCatching { context.cacheDir.usableSpace }.getOrDefault(0L)
                            if (freeBytes in 1L until 64L * 1024L * 1024L) {
                                writeMbps = "—"
                                readMbps = "—"
                                running = false
                                phase = "Ruang cache tidak cukup (butuh minimal 64 MB bebas)."
                                return@Button
                            }
                            readMbps = "..."
                            interpretation = ""
                            phase = "Menyiapkan 32 MB pola data acak & menulis (fsync) ke flash internal..."
                            benchJob = scope.launch(Dispatchers.IO) {
                                val tmpFile = File(context.cacheDir, "lynx_storage_bench.tmp")
                                try {
                                    // Non-zero pseudo-random pattern prevents controller zero-page deduplication
                                    val rng = Random(System.nanoTime())
                                    val block = ByteArray(1024 * 1024).also { rng.nextBytes(it) }
                                    val totalMb = 32
                                    val t0 = System.nanoTime()
                                    FileOutputStream(tmpFile).use { fos ->
                                        repeat(totalMb) { i ->
                                            if (!isActive) throw CancellationException()
                                            // Slightly mutate byte 0 each block so blocks differ
                                            block[0] = (block[0] + i).toByte()
                                            fos.write(block)
                                        }
                                        fos.flush()
                                        fos.fd.sync()
                                    }
                                    val writeSec = (System.nanoTime() - t0) / 1_000_000_000.0
                                    val wSpeed = totalMb / writeSec.coerceAtLeast(0.001)
                                    val wRes = String.format(Locale.US, "%.1f MB/s", wSpeed)
                                    withContext(Dispatchers.Main) {
                                        writeMbps = wRes
                                        phase = "Membaca ulang 32 MB dari penyimpanan..."
                                    }

                                    val readBuf = ByteArray(1024 * 1024)
                                    val t1 = System.nanoTime()
                                    FileInputStream(tmpFile).use { fis ->
                                        while (fis.read(readBuf) > 0) {
                                            if (!isActive) throw CancellationException()
                                        }
                                    }
                                    val readSec = (System.nanoTime() - t1) / 1_000_000_000.0
                                    val rSpeed = totalMb / readSec.coerceAtLeast(0.001)
                                    val rRes = String.format(Locale.US, "%.1f MB/s", rSpeed)
                                    val summary = interpretStorageSpeed(wSpeed, rSpeed)
                                    withContext(Dispatchers.Main) {
                                        readMbps = rRes
                                        interpretation = summary
                                        phase = "Selesai. File sementara 32 MB telah dihapus."
                                    }
                                } catch (_: CancellationException) {
                                    withContext(Dispatchers.Main) {
                                        writeMbps = "—"
                                        readMbps = "—"
                                        phase = "Uji dibatalkan. File sementara dibersihkan."
                                    }
                                } catch (e: Throwable) {
                                    withContext(Dispatchers.Main) {
                                        if (writeMbps == "...") writeMbps = "—"
                                        if (readMbps == "...") readMbps = "—"
                                        phase = "Gagal uji storage: ${e.message ?: e.javaClass.simpleName}"
                                    }
                                } finally {
                                    runCatching { tmpFile.delete() }
                                    withContext(Dispatchers.Main) { running = false }
                                }
                            }
                        },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Mulai Uji 32 MB")
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private const val LEGACY_CONSTELLATION_IRNSS = 7

@SuppressLint("MissingPermission")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GnssSatelliteTestSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var hasLocPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    var isGpsEnabled by remember {
        mutableStateOf(
            runCatching {
                (context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager)
                    ?.isProviderEnabled(LocationManager.GPS_PROVIDER) ?: false
            }.getOrDefault(false)
        )
    }
    var inViewCount by remember { mutableIntStateOf(0) }
    var usedInFixCount by remember { mutableIntStateOf(0) }
    var constellations by remember { mutableStateOf<Map<String, Triple<Int, Int, Float>>>(emptyMap()) }
    var statusText by remember { mutableStateOf("Menunggu sinyal satelit GNSS (uji di dekat jendela / luar ruangan)...") }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasLocPerm = granted
        if (!granted) statusText = "Izin lokasi diperlukan Android untuk membaca status satelit GNSS."
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isGpsEnabled = runCatching {
                    (context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager)
                        ?.isProviderEnabled(LocationManager.GPS_PROVIDER) ?: false
                }.getOrDefault(false)
                hasLocPerm = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isFg = rememberIsResumedForeground()
    DisposableEffect(hasLocPerm, isGpsEnabled, isFg) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (!hasLocPerm || lm == null || !isFg) {
            onDispose { }
        } else {
            val gnssEnabled = runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
            isGpsEnabled = gnssEnabled
            if (!gnssEnabled) {
                statusText = "GPS/Lokasi perangkat sedang nonaktif. Aktifkan Lokasi untuk memindai satelit."
                return@DisposableEffect onDispose { }
            }
            statusText = "Menunggu sinyal satelit GNSS (uji di dekat jendela / luar ruangan)..."
            val cb = object : GnssStatus.Callback() {
                override fun onStarted() {
                    statusText = "Receiver GNSS aktif — memindai satelit..."
                }
                override fun onFirstFix(ttffMillis: Int) {
                    statusText = "First Fix tercapai (${ttffMillis} ms)"
                }
                override fun onSatelliteStatusChanged(status: GnssStatus) {
                    val total = status.satelliteCount
                    var used = 0
                    val counts = linkedMapOf<String, IntArray>()
                    val cn0Sums = linkedMapOf<String, Float>()
                    for (i in 0 until total) {
                        val isUsed = status.usedInFix(i)
                        if (isUsed) used++
                        val cType = status.getConstellationType(i)
                        val cName = when {
                            cType == GnssStatus.CONSTELLATION_GPS -> "GPS (US)"
                            cType == GnssStatus.CONSTELLATION_GLONASS -> "GLONASS (RU)"
                            cType == GnssStatus.CONSTELLATION_GALILEO -> "Galileo (EU)"
                            cType == GnssStatus.CONSTELLATION_BEIDOU -> "BeiDou (CN)"
                            cType == GnssStatus.CONSTELLATION_QZSS -> "QZSS (JP)"
                            cType == GnssStatus.CONSTELLATION_SBAS -> "SBAS"
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && cType == GnssStatus.CONSTELLATION_IRNSS -> "NavIC / IRNSS"
                            cType == LEGACY_CONSTELLATION_IRNSS -> "NavIC / IRNSS"
                            else -> "Lainnya"
                        }
                        val arr = counts.getOrPut(cName) { intArrayOf(0, 0, 0) }
                        arr[0] += 1
                        if (isUsed) arr[1] += 1
                        val cn0 = status.getCn0DbHz(i)
                        if (cn0 > 0f) {
                            cn0Sums[cName] = (cn0Sums[cName] ?: 0f) + cn0
                            arr[2] += 1
                        }
                    }
                    val map = linkedMapOf<String, Triple<Int, Int, Float>>()
                    counts.forEach { (k, arr) ->
                        val avgCn0 = if (arr[2] > 0) (cn0Sums[k] ?: 0f) / arr[2] else 0f
                        map[k] = Triple(arr[0], arr[1], avgCn0)
                    }
                    inViewCount = total
                    usedInFixCount = used
                    constellations = map
                    statusText = "Live: $total satelit terlihat · $used digunakan untuk lock posisi"
                }
            }
            val locListener = android.location.LocationListener { }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    lm.registerGnssStatusCallback(ContextCompat.getMainExecutor(context), cb)
                } else {
                    @Suppress("DEPRECATION")
                    lm.registerGnssStatusCallback(cb, Handler(Looper.getMainLooper()))
                }
                if (lm.allProviders.contains(LocationManager.GPS_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1500L, 0f, locListener, Looper.getMainLooper())
                }
            }.onFailure { e ->
                statusText = "Gagal mengaktifkan receiver GNSS: ${e.message ?: e.javaClass.simpleName}"
            }
            onDispose {
                runCatching {
                    lm.unregisterGnssStatusCallback(cb)
                    lm.removeUpdates(locListener)
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("GNSS / GPS Live Satellites", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("GPS · GLONASS · Galileo · BeiDou · QZSS · NavIC", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Tutup") }
            }

            if (!hasLocPerm) {
                Text(
                    "Android mensyaratkan izin Lokasi presisi untuk membaca jumlah satelit GNSS secara real-time.",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { permLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) },
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text("Berikan Izin Lokasi")
                }
            } else {
                if (!isGpsEnabled) {
                    FilledTonalButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }.onFailure { e ->
                                statusText = "Gagal membuka pengaturan Lokasi: ${e.message ?: e.javaClass.simpleName}"
                            }
                        },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Buka Lokasi", fontSize = 13.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Satelit Terlihat", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("$inViewCount", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Used in Fix", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("$usedInFixCount", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
                Text(statusText, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Panduan kekuatan sinyal (dB-Hz): di bawah 20 = lemah · 20–30 = sedang · di atas 30 = kuat. Pindah ke ruang terbuka jika belum terkunci.",
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
                if (constellations.isNotEmpty()) {
                    constellations.forEach { (name, stats) ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    name,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                val cn0Str = if (stats.third > 0f) String.format(Locale.US, " · %.0f dB-Hz", stats.third) else ""
                                Text(
                                    "${stats.first} terlihat · ${stats.second} fix$cn0Str",
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TouchSamplingRateDialog(onDismiss: () -> Unit) {
    var currentHz by remember { mutableIntStateOf(0) }
    var peakHz by remember { mutableIntStateOf(0) }
    var sampleCount by remember { mutableIntStateOf(0) }
    var lastPos by remember { mutableStateOf<Offset?>(null) }
    val trail = remember { mutableStateListOf<Offset>() }
    val primaryCol = MaterialTheme.colorScheme.primary
    val safeCol = LocalLynxSemanticColors.current.safe
    val density = LocalDensity.current
    val outerRadiusPx = remember(density) { with(density) { 30.dp.toPx() } }
    val innerRadiusPx = remember(density) { with(density) { 4.dp.toPx() } }
    val strokePx = remember(density) { with(density) { 2.dp.toPx() } }
    val trailStrokePx = remember(density) { with(density) { 3.dp.toPx() } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        KeepScreenOnInDialog()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .pointerInput(Unit) {
                    var windowStartNs = 0L
                    var samplesInWindow = 0
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val first = ev.changes.firstOrNull { it.pressed }
                            if (first != null) {
                                lastPos = first.position
                                first.historical.forEach { h ->
                                    trail.add(h.position)
                                    if (trail.size > 24) trail.removeAt(0)
                                }
                                trail.add(first.position)
                                if (trail.size > 24) trail.removeAt(0)

                                val now = System.nanoTime()
                                if (windowStartNs == 0L) windowStartNs = now
                                val batchSamples = 1 + first.historical.size
                                samplesInWindow += batchSamples
                                sampleCount += batchSamples
                                val elapsedNs = now - windowStartNs
                                if (elapsedNs >= 350_000_000L) {
                                    val hz = ((samplesInWindow * 1_000_000_000.0) / elapsedNs).roundToInt()
                                    currentHz = hz
                                    if (hz > peakHz) peakHz = hz
                                    windowStartNs = now
                                    samplesInWindow = 0
                                }
                            } else {
                                lastPos = null
                                trail.clear()
                                windowStartNs = 0L
                                samplesInWindow = 0
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (trail.size > 1) {
                    for (i in 1 until trail.size) {
                        val alpha = i.toFloat() / trail.size.toFloat()
                        drawLine(
                            color = primaryCol.copy(alpha = alpha * 0.65f),
                            start = trail[i - 1],
                            end = trail[i],
                            strokeWidth = trailStrokePx * alpha.coerceAtLeast(0.3f),
                            cap = StrokeCap.Round
                        )
                    }
                }
                lastPos?.let { p ->
                    drawCircle(primaryCol.copy(alpha = 0.22f), radius = outerRadiusPx, center = p)
                    drawCircle(primaryCol, radius = outerRadiusPx, center = p, style = Stroke(width = strokePx))
                    drawCircle(primaryCol, radius = innerRadiusPx, center = p)
                }
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .displayCutoutPadding()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "Touch Sampling Rate Tester",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Live: $currentHz Hz · Puncak: $peakHz Hz · Sampel: $sampleCount",
                        color = safeCol,
                        fontSize = 12.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        "Gesek jari cepat & memutar di tengah layar. Sampling rate adalah kecepatan layar membaca sentuhan (berbeda dari refresh rate tampilan Hz).",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    )
                }
            }

            // Bottom corner action bar so fast central swipes never accidentally close the test
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .displayCutoutPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (peakHz > 0) {
                    FilledTonalButton(
                        onClick = {
                            currentHz = 0
                            peakHz = 0
                            sampleCount = 0
                        },
                        shape = CircleShape,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Reset")
                    }
                }
                Button(
                    onClick = onDismiss,
                    shape = CircleShape,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Tutup")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompassLevelTestSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var azimuthDeg by remember { mutableFloatStateOf(0f) }
    var rawUpX by remember { mutableFloatStateOf(0f) }
    var rawUpY by remember { mutableFloatStateOf(0f) }
    var rawPitchDeg by remember { mutableFloatStateOf(0f) }
    var rawRollDeg by remember { mutableFloatStateOf(0f) }
    var pitchOffset by remember { mutableFloatStateOf(0f) }
    var rollOffset by remember { mutableFloatStateOf(0f) }
    var hasCompassSensor by remember { mutableStateOf(true) }
    var hasAccelSensor by remember { mutableStateOf(true) }
    var sensorHint by remember { mutableStateOf("Fusi sensor orientasi real-time") }
    var accuracyLabel by remember { mutableStateOf("") }

    val primaryCol = MaterialTheme.colorScheme.primary
    val safeCol = LocalLynxSemanticColors.current.safe
    val errCol = MaterialTheme.colorScheme.error
    val outlineCol = MaterialTheme.colorScheme.outlineVariant
    val labelColorInt = MaterialTheme.colorScheme.onSurface.toArgb()

    val isIndonesian = remember(context) {
        val sel = com.noir.lynx.core.locale.AppLocale.selected(context)
        val sysLang = context.resources.configuration.locales[0]?.language
        sel == com.noir.lynx.core.locale.AppLocale.INDONESIAN ||
            (sel == com.noir.lynx.core.locale.AppLocale.SYSTEM && (sysLang == "in" || sysLang == "id"))
    }
    val cardinals = remember(isIndonesian) {
        if (isIndonesian) arrayOf("U", "T", "S", "B") else arrayOf("N", "E", "S", "W")
    }

    val isCompassFg = rememberIsResumedForeground()
    DisposableEffect(isCompassFg) {
        if (!isCompassFg) {
            return@DisposableEffect onDispose { }
        }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val rotVec = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val acc = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val mag = sm?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        val gravity = FloatArray(3)
        val geomag = FloatArray(3)
        val rot = FloatArray(9)
        val remappedRot = FloatArray(9)
        val orient = FloatArray(3)
        var hasAcc = false
        var hasMag = false

        fun updateOrientationAndTilt(srcRot: FloatArray?, dispRotation: Int, ux: Float, uy: Float, uz: Float) {
            if (srcRot != null) {
                val (axisX, axisY) = when (dispRotation) {
                    Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                    Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                    Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                    else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
                }
                if (SensorManager.remapCoordinateSystem(srcRot, axisX, axisY, remappedRot)) {
                    SensorManager.getOrientation(remappedRot, orient)
                } else {
                    SensorManager.getOrientation(srcRot, orient)
                }
                azimuthDeg = ((Math.toDegrees(orient[0].toDouble()) + 360.0) % 360.0).toFloat()
            }
            val (dx, dy) = when (dispRotation) {
                Surface.ROTATION_90 -> -uy to ux
                Surface.ROTATION_180 -> -ux to -uy
                Surface.ROTATION_270 -> uy to -ux
                else -> ux to uy
            }
            rawUpX = dx.coerceIn(-1f, 1f)
            rawUpY = dy.coerceIn(-1f, 1f)
            val gZ = uz.coerceAtLeast(0.01f)
            rawRollDeg = Math.toDegrees(atan2(rawUpX.toDouble(), gZ.toDouble())).toFloat()
            rawPitchDeg = Math.toDegrees(atan2(rawUpY.toDouble(), gZ.toDouble())).toFloat()
        }

        hasCompassSensor = rotVec != null || (acc != null && mag != null)
        hasAccelSensor = rotVec != null || acc != null
        sensorHint = when {
            rotVec != null -> "Rotation Vector (fusi hardware stabil)"
            acc != null && mag != null -> "Accelerometer + Magnetometer (putar pola angka 8 jika perlu kalibrasi)"
            acc != null -> "Magnetometer tidak tersedia — hanya Waterpass yang aktif"
            else -> "Sensor orientasi tidak tersedia di perangkat ini"
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val dispRotation = currentDisplayRotation(context)
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rot, event.values)
                        // Row 3 of R (rot[6..8]) is world UP (0,0,1) in natural device coordinates.
                        updateOrientationAndTilt(rot, dispRotation, rot[6], rot[7], rot[8])
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        val alpha = 0.25f
                        if (!hasAcc) {
                            System.arraycopy(event.values, 0, gravity, 0, 3)
                            hasAcc = true
                        } else {
                            for (i in 0..2) gravity[i] += alpha * (event.values[i] - gravity[i])
                        }
                        if (rotVec == null) {
                            val norm = sqrt(gravity[0] * gravity[0] + gravity[1] * gravity[1] + gravity[2] * gravity[2]).coerceAtLeast(0.01f)
                            val ux = gravity[0] / norm
                            val uy = gravity[1] / norm
                            val uz = gravity[2] / norm
                            val hasRotMat = hasMag && SensorManager.getRotationMatrix(rot, null, gravity, geomag)
                            updateOrientationAndTilt(if (hasRotMat) rot else null, dispRotation, ux, uy, uz)
                        }
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        val alpha = 0.25f
                        if (!hasMag) {
                            System.arraycopy(event.values, 0, geomag, 0, 3)
                            hasMag = true
                        } else {
                            for (i in 0..2) geomag[i] += alpha * (event.values[i] - geomag[i])
                        }
                        if (rotVec == null && hasAcc && SensorManager.getRotationMatrix(rot, null, gravity, geomag)) {
                            val norm = sqrt(gravity[0] * gravity[0] + gravity[1] * gravity[1] + gravity[2] * gravity[2]).coerceAtLeast(0.01f)
                            updateOrientationAndTilt(rot, dispRotation, gravity[0] / norm, gravity[1] / norm, gravity[2] / norm)
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                accuracyLabel = when (accuracy) {
                    SensorManager.SENSOR_STATUS_UNRELIABLE -> "Akurasi tidak stabil — jauhkan dari magnet & putar ponsel membentuk angka 8"
                    SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "Akurasi rendah — putar ponsel membentuk angka 8 untuk kalibrasi"
                    SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Akurasi sedang"
                    SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "Akurasi tinggi"
                    else -> ""
                }
            }
        }
        if (sm != null) {
            if (rotVec != null) {
                sm.registerListener(listener, rotVec, SensorManager.SENSOR_DELAY_UI)
            } else {
                acc?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
                mag?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
            }
        }
        onDispose { sm?.unregisterListener(listener) }
    }

    val pitchDeg = rawPitchDeg - pitchOffset
    val rollDeg = rawRollDeg - rollOffset
    val cardinal = remember(azimuthDeg, isIndonesian) {
        val dirs = if (isIndonesian) {
            arrayOf("U", "TL", "T", "TG", "S", "BD", "B", "BL")
        } else {
            arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        }
        dirs[((azimuthDeg + 22.5f) / 45f).toInt() % 8]
    }
    val isLevel = abs(pitchDeg) <= 2.0f && abs(rollDeg) <= 2.0f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Kompas Digital & Waterpass", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(sensorHint, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Tutup") }
            }

            if (accuracyLabel.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = accuracyLabel,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Arah Kompas",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (hasCompassSensor) {
                            Canvas(modifier = Modifier.size(116.dp)) {
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val outerPad = 22.dp.toPx()
                                val r = (size.minDimension / 2f - outerPad).coerceAtLeast(16.dp.toPx())
                                val ringStroke = 1.5.dp.toPx()
                                val northInset = 5.dp.toPx()
                                val southInset = 9.dp.toPx()
                                val northStroke = 3.dp.toPx()
                                val southStroke = 2.dp.toPx()
                                val centerDotRadius = 3.dp.toPx()
                                drawCircle(outlineCol, radius = r, center = Offset(cx, cy), style = Stroke(width = ringStroke))
                                // Draw cardinal labels cleanly inside the reserved 22.dp canvas margin
                                val paint = android.graphics.Paint().apply {
                                    color = labelColorInt
                                    textAlign = android.graphics.Paint.Align.CENTER
                                    textSize = 11.sp.toPx()
                                    isAntiAlias = true
                                    isFakeBoldText = true
                                }
                                val fm = paint.fontMetrics
                                val vOffset = -(fm.ascent + fm.descent) / 2f
                                val labelDist = r + 12.dp.toPx()
                                drawContext.canvas.nativeCanvas.drawText(cardinals[0], cx, cy - labelDist + vOffset, paint) // N/U
                                drawContext.canvas.nativeCanvas.drawText(cardinals[1], cx + labelDist, cy + vOffset, paint) // E/T
                                drawContext.canvas.nativeCanvas.drawText(cardinals[2], cx, cy + labelDist + vOffset, paint) // S/S
                                drawContext.canvas.nativeCanvas.drawText(cardinals[3], cx - labelDist, cy + vOffset, paint) // W/B

                                val rad = Math.toRadians((-azimuthDeg).toDouble())
                                val northLen = (r - northInset).coerceAtLeast(4.dp.toPx())
                                val southLen = (r - southInset).coerceAtLeast(4.dp.toPx())
                                val nx = cx + (sin(rad) * northLen).toFloat()
                                val ny = cy - (cos(rad) * northLen).toFloat()
                                val sx = cx - (sin(rad) * southLen).toFloat()
                                val sy = cy + (cos(rad) * southLen).toFloat()
                                drawLine(errCol, Offset(cx, cy), Offset(nx, ny), strokeWidth = northStroke, cap = StrokeCap.Round)
                                drawLine(outlineCol, Offset(cx, cy), Offset(sx, sy), strokeWidth = southStroke, cap = StrokeCap.Round)
                                drawCircle(primaryCol, radius = centerDotRadius, center = Offset(cx, cy))
                            }
                            Text(
                                text = "${azimuthDeg.roundToInt()}° $cardinal",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace
                            )
                        } else {
                            Box(
                                modifier = Modifier.size(116.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Sensor kompas (magnetometer) tidak tersedia.",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Text("Tidak tersedia", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            if (isLevel) "Waterpass (Datar)" else "Kemiringan (P / R)",
                            fontSize = 11.5.sp,
                            color = if (isLevel) safeCol else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (hasAccelSensor) {
                            Canvas(modifier = Modifier.size(116.dp)) {
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val outerPad = 8.dp.toPx()
                                val r = (size.minDimension / 2f - outerPad).coerceAtLeast(16.dp.toPx())
                                val outerStroke = 1.5.dp.toPx()
                                val innerStroke = 1.dp.toPx()
                                val bubbleTravel = (r - 8.dp.toPx()).coerceAtLeast(0f)
                                val bubbleHaloRadius = 9.dp.toPx()
                                val bubbleCoreRadius = 5.5.dp.toPx()
                                drawCircle(outlineCol, radius = r, center = Offset(cx, cy), style = Stroke(width = outerStroke))
                                drawCircle(outlineCol.copy(alpha = 0.5f), radius = r * 0.35f, center = Offset(cx, cy), style = Stroke(width = innerStroke))
                                // Physical bubble floats UP (toward raised edge), remapped to active display rotation:
                                // Right edge raised -> +rollDeg -> bubble right (+x)
                                // Top edge raised   -> +pitchDeg -> bubble up (-y)
                                val bx = (cx + (rollDeg / 45f).coerceIn(-1f, 1f) * bubbleTravel)
                                val by = (cy - (pitchDeg / 45f).coerceIn(-1f, 1f) * bubbleTravel)
                                val bCol = if (isLevel) safeCol else primaryCol
                                drawCircle(bCol.copy(alpha = 0.32f), radius = bubbleHaloRadius, center = Offset(bx, by))
                                drawCircle(bCol, radius = bubbleCoreRadius, center = Offset(bx, by))
                            }
                            Text(
                                String.format(Locale.US, "%.1f° / %.1f°", pitchDeg, rollDeg),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace
                            )
                        } else {
                            Box(
                                modifier = Modifier.size(116.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Sensor kemiringan tidak tersedia.",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Text("Tidak tersedia", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            if (hasAccelSensor) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            pitchOffset = rawPitchDeg
                            rollOffset = rawRollDeg
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text("Set Titik Nol", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    if (pitchOffset != 0f || rollOffset != 0f) {
                        OutlinedButton(
                            onClick = {
                                pitchOffset = 0f
                                rollOffset = 0f
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Text("Reset Nol", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@SuppressLint("MissingPermission")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MicEarpieceKeysTestSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val semantic = LocalLynxSemanticColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var hasMicPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var micRunning by remember { mutableStateOf(false) }
    var micDbfs by remember { mutableStateOf("— dBFS") }
    var micLevel by remember { mutableFloatStateOf(0f) }
    var micError by remember { mutableStateOf<String?>(null) }
    var earpiecePlaying by remember { mutableStateOf(false) }
    var earpieceError by remember { mutableStateOf<String?>(null) }
    var earpieceJob by remember { mutableStateOf<Job?>(null) }
    var volUpCount by remember { mutableIntStateOf(0) }
    var volDownCount by remember { mutableIntStateOf(0) }
    var lastKeyPressed by remember { mutableStateOf("Tekan tombol Vol+ atau Vol- sekarang") }

    val am = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    var isVoiceCallMuted by remember {
        mutableStateOf((am?.getStreamVolume(AudioManager.STREAM_VOICE_CALL) ?: 1) == 0)
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMicPerm = granted
        if (!granted) micError = "Izin mikrofon ditolak."
    }

    DisposableEffect(context, am) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                isVoiceCallMuted = (am?.getStreamVolume(AudioManager.STREAM_VOICE_CALL) ?: 1) == 0
            }
        }
        val filter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
        }
        onDispose {
            earpieceJob?.cancel()
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    LaunchedEffect(Unit) {
        delay(120L)
        runCatching { focusRequester.requestFocus() }
    }

    val isMicFg = rememberIsResumedForeground()
    LaunchedEffect(isMicFg) {
        if (!isMicFg) {
            micRunning = false
            earpieceJob?.cancel()
            earpieceJob = null
            earpiecePlaying = false
        }
    }

    LaunchedEffect(micRunning, hasMicPerm, isMicFg) {
        if (!micRunning || !hasMicPerm || !isMicFg) {
            micLevel = 0f
            return@LaunchedEffect
        }
        micError = null
        withContext(Dispatchers.IO) {
            val sr = 16000
            val bufSize = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(2048)
            val rec = runCatching {
                AudioRecord(MediaRecorder.AudioSource.MIC, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize)
            }.getOrNull()
            if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { rec?.release() }
                withContext(Dispatchers.Main) {
                    micError = "Mikrofon gagal diinisialisasi (mungkin sedang dipakai aplikasi lain)."
                    micRunning = false
                }
                return@withContext
            }
            val buf = ShortArray(bufSize / 2)
            try {
                rec.startRecording()
                while (micRunning && isActive) {
                    val read = rec.read(buf, 0, buf.size)
                    if (read > 0) {
                        var sum = 0.0
                        for (i in 0 until read) {
                            val v = buf[i].toDouble()
                            sum += v * v
                        }
                        val rms = sqrt(sum / read).coerceAtLeast(1.0)
                        // Honest relative digital level (dBFS): 0 dBFS = peak, -90 dBFS = noise floor
                        val dbfs = (20.0 * log10(rms / 32768.0)).coerceIn(-90.0, 0.0)
                        val norm = ((dbfs + 70.0) / 70.0).toFloat().coerceIn(0f, 1f)
                        val formatted = String.format(Locale.US, "%.1f dBFS", dbfs)
                        withContext(Dispatchers.Main) {
                            micDbfs = formatted
                            micLevel = norm
                        }
                    }
                }
            } catch (_: CancellationException) {
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    micError = "Error mikrofon: ${e.message ?: e.javaClass.simpleName}"
                    micRunning = false
                }
            } finally {
                runCatching { rec.stop(); rec.release() }
            }
        }
    }

    val handleKey: (KeyEvent) -> Boolean = { keyEvent ->
        if (keyEvent.action == KeyEvent.ACTION_DOWN) {
            val allowSystemVolume = isVoiceCallMuted || earpiecePlaying
            when (keyEvent.keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    volUpCount++
                    lastKeyPressed = "Terdeteksi: Volume Up ✓"
                    !allowSystemVolume
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    volDownCount++
                    lastKeyPressed = "Terdeteksi: Volume Down ✓"
                    !allowSystemVolume
                }
                else -> false
            }
        } else false
    }

    ModalBottomSheet(
        onDismissRequest = {
            micRunning = false
            earpieceJob?.cancel()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { ev -> handleKey(ev.nativeKeyEvent) }
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Mikrofon, Earpiece & Tombol", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("Uji level dBFS relatif, speaker telinga & Vol+/Vol-", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(
                    onClick = {
                        micRunning = false
                        earpieceJob?.cancel()
                        onDismiss()
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Tutup") }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                "Level Mikrofon Live (relatif)",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                micDbfs,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = {
                                if (!hasMicPerm) permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                else micRunning = !micRunning
                                runCatching { focusRequester.requestFocus() }
                            },
                            shape = CircleShape,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(if (!hasMicPerm) "Izin Mic" else if (micRunning) "Stop" else "Uji Mic", fontSize = 12.sp)
                        }
                    }
                    Text(
                        "Skala dBFS (relatif digital, bukan SPL terkalibrasi): 0 dBFS = sangat keras · −60 dBFS = hening.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LinearProgressIndicator(
                        progress = { micLevel },
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = when {
                            micLevel > 0.85f -> MaterialTheme.colorScheme.error
                            micLevel > 0.55f -> semantic.warn
                            else -> semantic.safe
                        },
                        trackColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    )
                    val currentMicError = micError
                    if (!currentMicError.isNullOrBlank()) {
                        Text(currentMicError, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            if (isVoiceCallMuted) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Volume panggilan (STREAM_VOICE_CALL) sedang 0. Naikkan volume panggilan agar nada Earpiece terdengar.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
            val currentEarpieceError = earpieceError
            if (!currentEarpieceError.isNullOrBlank()) {
                Text(currentEarpieceError, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error)
            }

            FilledTonalButton(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                enabled = !earpiecePlaying,
                onClick = {
                    earpieceError = null
                    earpiecePlaying = true
                    runCatching { focusRequester.requestFocus() }
                    earpieceJob = scope.launch {
                        try {
                            playEarpieceTone(context)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (e: Throwable) {
                            earpieceError = "Gagal memutar Earpiece: ${e.message ?: e.javaClass.simpleName}"
                        } finally {
                            earpiecePlaying = false
                        }
                    }
                }
            ) {
                Text(
                    if (earpiecePlaying) "Memutar nada di Earpiece (dekatkan ke telinga)..." else "Uji Speaker Telinga (Earpiece · 660 Hz)",
                    textAlign = TextAlign.Center
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { runCatching { focusRequester.requestFocus() } }
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            lastKeyPressed,
                            fontSize = 12.sp,
                            color = if (volUpCount > 0 || volDownCount > 0) semantic.safe else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (volUpCount > 0 || volDownCount > 0) {
                            TextButton(
                                onClick = {
                                    volUpCount = 0
                                    volDownCount = 0
                                    lastKeyPressed = "Tekan tombol Vol+ atau Vol- sekarang"
                                    runCatching { focusRequester.requestFocus() }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Reset", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            color = if (volUpCount > 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Text(
                                text = "Vol + : ${volUpCount}×",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                color = if (volUpCount > 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            color = if (volDownCount > 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Text(
                                text = "Vol − : ${volDownCount}×",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                color = if (volDownCount > 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private suspend fun playEarpieceTone(context: Context) {
    val sampleRate = 44100
    val numFrames = sampleRate // 1 sec
    val pcm = withContext(Dispatchers.Default) {
        ShortArray(numFrames).also { arr ->
            for (i in 0 until numFrames) {
                val env = when {
                    i < 1000 -> i / 1000.0
                    i > numFrames - 1000 -> (numFrames - i) / 1000.0
                    else -> 1.0
                }
                arr[i] = (sin(2.0 * PI * 660.0 * i / sampleRate) * 16000.0 * env).toInt().toShort()
            }
        }
    }
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    val prevMode = am?.mode ?: AudioManager.MODE_NORMAL
    @Suppress("DEPRECATION")
    val prevSpeaker = am?.isSpeakerphoneOn ?: false
    val voiceAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    var focusReq: AudioFocusRequest? = null
    var track: AudioTrack? = null
    try {
        if (am != null) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(voiceAttrs)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener { }
                .build()
            if (am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                focusReq = req
            }
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            am.isSpeakerphoneOn = false
        }
        val minBuf = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(pcm.size * 2)
        track = withContext(Dispatchers.IO) {
            AudioTrack.Builder()
                .setAudioAttributes(voiceAttrs)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        }
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            throw IllegalStateException("AudioTrack earpiece gagal diinisialisasi")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && am != null) {
            val earpiece = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
            if (earpiece != null) {
                track.preferredDevice = earpiece
            }
        }
        track.write(pcm, 0, pcm.size)
        track.play()
        delay(1050L)
    } finally {
        runCatching { track?.stop() }
        runCatching { track?.release() }
        runCatching {
            if (am != null) {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = prevSpeaker
                am.mode = prevMode
                focusReq?.let { am.abandonAudioFocusRequest(it) }
            }
        }
    }
}
