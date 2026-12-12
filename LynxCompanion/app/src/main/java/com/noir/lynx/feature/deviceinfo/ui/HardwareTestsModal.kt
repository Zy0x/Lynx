package com.noir.lynx.feature.deviceinfo.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.log10
import kotlin.math.sqrt
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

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
            "Gradien RGB" to Color.Transparent
        )
    }
    var index by remember { mutableIntStateOf(0) }
    val (label, color) = swatches[index]

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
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
                .clickable { index = (index + 1) % swatches.size }
        ) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 16.dp),
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.58f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "$label · Ketuk ganti (${index + 1}/${swatches.size})",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Tutup",
                        tint = Color.White,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { onDismiss() }
                    )
                }
            }
        }
    }
}

@Composable
fun MultiTouchTestDialog(onDismiss: () -> Unit) {
    val activePointers = remember { mutableStateMapOf<Long, Offset>() }
    var maxSimultaneous by remember { mutableIntStateOf(0) }
    val palette = remember {
        listOf(
            Color(0xFF38BDF8), Color(0xFF4ADE80), Color(0xFFFBBF24),
            Color(0xFFF472B6), Color(0xFFA78BFA), Color(0xFFFB7185),
            Color(0xFF2DD4BF), Color(0xFFF97316), Color(0xFFE879F9), Color(0xFF60A5FA)
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0A0D))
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
                activePointers.entries.forEachIndexed { idx, (_, pos) ->
                    val col = palette[idx % palette.size]
                    drawLine(col.copy(alpha = 0.35f), Offset(0f, pos.y), Offset(size.width, pos.y), strokeWidth = 2f)
                    drawLine(col.copy(alpha = 0.35f), Offset(pos.x, 0f), Offset(pos.x, size.height), strokeWidth = 2f)
                    drawCircle(col.copy(alpha = 0.25f), radius = 84f, center = pos)
                    drawCircle(col, radius = 84f, center = pos, style = Stroke(width = 4f))
                    drawCircle(col, radius = 10f, center = pos)
                }
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF18181F).copy(alpha = 0.92f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Multi-Touch Tester",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Aktif: ${activePointers.size} jari · Rekor Maks: $maxSimultaneous jari",
                            color = Color(0xFF9CA3AF),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Tutup", color = Color(0xFF38BDF8), fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (activePointers.isNotEmpty()) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 20.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF18181F).copy(alpha = 0.88f)
                ) {
                    val coords = activePointers.entries.take(5).mapIndexed { i, (_, p) ->
                        "#${i + 1}(${p.x.roundToInt()},${p.y.roundToInt()})"
                    }.joinToString("  ")
                    Text(
                        text = coords,
                        color = Color(0xFFE5E7EB),
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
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
    var playingChannel by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Tes Haptic & Speaker", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Uji motor getar & kanal audio kiri/kanan (440 Hz)",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onDismiss) { Text("Tutup") }
            }

            Text("Motor Getar / Haptic", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    modifier = Modifier.weight(1f),
                    onClick = { triggerVibration(context, longArrayOf(0, 80)) }
                ) {
                    Icon(Icons.Default.Vibration, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Single", fontSize = 12.sp)
                }
                FilledTonalButton(
                    modifier = Modifier.weight(1f),
                    onClick = { triggerVibration(context, longArrayOf(0, 70, 90, 70)) }
                ) {
                    Text("Double", fontSize = 12.sp)
                }
                FilledTonalButton(
                    modifier = Modifier.weight(1f),
                    onClick = { triggerVibration(context, longArrayOf(0, 260)) }
                ) {
                    Text("Panjang", fontSize = 12.sp)
                }
            }

            Text("Speaker Stereo / Mono (440 Hz · 1 dtk)", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Kiri" to 0, "Stereo" to 1, "Kanan" to 2).forEach { (label, mode) ->
                    val busy = playingChannel != null
                    FilledTonalButton(
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                        onClick = {
                            playingChannel = label
                            scope.launch(Dispatchers.IO) {
                                try {
                                    playTestTone(mode)
                                } finally {
                                    playingChannel = null
                                }
                            }
                        }
                    ) {
                        Icon(Icons.Default.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (playingChannel == label) "..." else label, fontSize = 12.sp)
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
        } ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vib.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(pattern, -1)
        }
    }
}

private fun playTestTone(channelMode: Int) {
    val sampleRate = 44100
    val durationSec = 1.0
    val numFrames = (sampleRate * durationSec).toInt()
    val pcm = ShortArray(numFrames * 2) // Stereo interleaved
    val freq = 440.0
    for (i in 0 until numFrames) {
        val env = when {
            i < 1000 -> i / 1000.0
            i > numFrames - 1000 -> (numFrames - i) / 1000.0
            else -> 1.0
        }
        val sample = (sin(2.0 * PI * freq * i / sampleRate) * 14000.0 * env).toInt().toShort()
        pcm[i * 2] = if (channelMode == 0 || channelMode == 1) sample else 0
        pcm[i * 2 + 1] = if (channelMode == 2 || channelMode == 1) sample else 0
    }
    runCatching {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(pcm.size * 2)
        val track = AudioTrack.Builder()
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
        track.write(pcm, 0, pcm.size)
        track.play()
        Thread.sleep(1050L)
        track.stop()
        track.release()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageSpeedTestSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf("Siap menguji 32 MB Sequential Read & Write di cache internal.") }
    var writeMbps by remember { mutableStateOf("—") }
    var readMbps by remember { mutableStateOf("—") }

    ModalBottomSheet(
        onDismissRequest = { if (!running) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Storage Quick Speed Test", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("32 MB Sequential Write (fsync) & Read", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onDismiss, enabled = !running) { Text("Tutup") }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Sequential Write", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(writeMbps, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Sequential Read", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(readMbps, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                    }
                }
            }

            if (running) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(phase, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Button(
                onClick = {
                    running = true
                    writeMbps = "..."
                    readMbps = "..."
                    phase = "Menulis 32 MB + fsync ke flash internal..."
                    scope.launch(Dispatchers.IO) {
                        val tmpFile = File(context.cacheDir, "lynx_storage_bench.tmp")
                        try {
                            val block = ByteArray(1024 * 1024) { (it and 0xFF).toByte() }
                            val totalMb = 32
                            val t0 = System.nanoTime()
                            FileOutputStream(tmpFile).use { fos ->
                                repeat(totalMb) { fos.write(block) }
                                fos.flush()
                                fos.fd.sync()
                            }
                            val writeSec = (System.nanoTime() - t0) / 1_000_000_000.0
                            writeMbps = String.format(Locale.US, "%.1f MB/s", totalMb / writeSec.coerceAtLeast(0.001))

                            phase = "Membaca ulang 32 MB sequential..."
                            val readBuf = ByteArray(1024 * 1024)
                            val t1 = System.nanoTime()
                            FileInputStream(tmpFile).use { fis ->
                                while (fis.read(readBuf) > 0) {
                                    // sequential read
                                }
                            }
                            val readSec = (System.nanoTime() - t1) / 1_000_000_000.0
                            readMbps = String.format(Locale.US, "%.1f MB/s", totalMb / readSec.coerceAtLeast(0.001))
                            phase = "Selesai. File sementara 32 MB sudah dihapus bersih."
                        } catch (e: Throwable) {
                            phase = "Gagal uji storage: ${e.message ?: e.javaClass.simpleName}"
                        } finally {
                            runCatching { tmpFile.delete() }
                            running = false
                        }
                    }
                },
                enabled = !running,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (running) "Menguji..." else "Mulai Uji 32 MB")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@SuppressLint("MissingPermission")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GnssSatelliteTestSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var hasLocPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    var inViewCount by remember { mutableIntStateOf(0) }
    var usedInFixCount by remember { mutableIntStateOf(0) }
    var constellations by remember { mutableStateOf<Map<String, Pair<Int, Int>>>(emptyMap()) }
    var statusText by remember { mutableStateOf("Menunggu sinyal satelit GNSS (uji di dekat jendela / luar ruangan)...") }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasLocPerm = granted
        if (!granted) statusText = "Izin lokasi diperlukan Android untuk membaca status satelit GNSS."
    }

    DisposableEffect(hasLocPerm) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (!hasLocPerm || lm == null) {
            onDispose { }
        } else {
            val gnssEnabled = runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
            if (!gnssEnabled) {
                statusText = "GPS/Lokasi HP sedang nonaktif. Aktifkan Lokasi untuk memindai satelit."
            }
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
                    val map = linkedMapOf<String, Pair<Int, Int>>()
                    for (i in 0 until total) {
                        val isUsed = status.usedInFix(i)
                        if (isUsed) used++
                        val cName = when (status.getConstellationType(i)) {
                            GnssStatus.CONSTELLATION_GPS -> "GPS (US)"
                            GnssStatus.CONSTELLATION_GLONASS -> "GLONASS (RU)"
                            GnssStatus.CONSTELLATION_GALILEO -> "Galileo (EU)"
                            GnssStatus.CONSTELLATION_BEIDOU -> "BeiDou (CN)"
                            GnssStatus.CONSTELLATION_QZSS -> "QZSS (JP)"
                            GnssStatus.CONSTELLATION_SBAS -> "SBAS"
                            7 -> "NavIC / IRNSS"
                            else -> "Lainnya"
                        }
                        val prev = map[cName] ?: (0 to 0)
                        map[cName] = (prev.first + 1) to (prev.second + if (isUsed) 1 else 0)
                    }
                    inViewCount = total
                    usedInFixCount = used
                    constellations = map
                    statusText = "Live: $total satelit terlihat · $used digunakan untuk lock posisi"
                }
            }
            val locListener = android.location.LocationListener { }
            runCatching {
                lm.registerGnssStatusCallback(cb, Handler(Looper.getMainLooper()))
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1500L, 0f, locListener, Looper.getMainLooper())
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
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("GNSS / GPS Live Satellites", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("GPS · GLONASS · Galileo · BeiDou · QZSS", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onDismiss) { Text("Tutup") }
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
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Berikan Izin Lokasi")
                }
            } else {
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
                if (constellations.isNotEmpty()) {
                    constellations.forEach { (name, pair) ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text("${pair.first} in-view · ${pair.second} fix", fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun TouchSamplingRateDialog(onDismiss: () -> Unit) {
    var currentHz by remember { mutableIntStateOf(0) }
    var peakHz by remember { mutableIntStateOf(0) }
    var sampleCount by remember { mutableIntStateOf(0) }
    var lastPos by remember { mutableStateOf<Offset?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0A0D))
                .pointerInput(Unit) {
                    var windowStartNs = 0L
                    var eventsInWindow = 0
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val first = ev.changes.firstOrNull { it.pressed }
                            if (first != null) {
                                lastPos = first.position
                                val now = System.nanoTime()
                                if (windowStartNs == 0L) windowStartNs = now
                                eventsInWindow++
                                sampleCount++
                                val elapsedNs = now - windowStartNs
                                if (elapsedNs >= 350_000_000L) {
                                    val hz = ((eventsInWindow * 1_000_000_000.0) / elapsedNs).roundToInt()
                                    currentHz = hz
                                    if (hz > peakHz) peakHz = hz
                                    windowStartNs = now
                                    eventsInWindow = 0
                                }
                            } else {
                                lastPos = null
                                windowStartNs = 0L
                                eventsInWindow = 0
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                lastPos?.let { p ->
                    drawCircle(Color(0xFF38BDF8).copy(alpha = 0.25f), radius = 90f, center = p)
                    drawCircle(Color(0xFF38BDF8), radius = 90f, center = p, style = Stroke(width = 4f))
                }
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(16.dp),
                shape = RoundedCornerShape(22.dp),
                color = Color(0xFF18181F).copy(alpha = 0.92f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Touch Sampling Rate Tester", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Live: $currentHz Hz · Puncak: $peakHz Hz · Sampel: $sampleCount",
                            color = Color(0xFF4ADE80),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            "Gesek jari Anda cepat & memutar di layar untuk mengukur Hz",
                            color = Color(0xFF9CA3AF),
                            fontSize = 11.sp
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Tutup", color = Color(0xFF38BDF8), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompassLevelTestSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var azimuthDeg by remember { mutableFloatStateOf(0f) }
    var pitchDeg by remember { mutableFloatStateOf(0f) }
    var rollDeg by remember { mutableFloatStateOf(0f) }

    DisposableEffect(Unit) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val acc = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val mag = sm?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        val gravity = FloatArray(3)
        val geomag = FloatArray(3)
        val rot = FloatArray(9)
        val orient = FloatArray(3)
        var hasAcc = false
        var hasMag = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(event.values, 0, gravity, 0, 3)
                        hasAcc = true
                        val g = sqrt(gravity[0] * gravity[0] + gravity[1] * gravity[1] + gravity[2] * gravity[2]).coerceAtLeast(0.01f)
                        pitchDeg = Math.toDegrees(atan2(gravity[1].toDouble(), gravity[2].toDouble())).toFloat()
                        rollDeg = Math.toDegrees(atan2((-gravity[0]).toDouble(), g.toDouble())).toFloat()
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, geomag, 0, 3)
                        hasMag = true
                    }
                }
                if (hasAcc && hasMag && SensorManager.getRotationMatrix(rot, null, gravity, geomag)) {
                    SensorManager.getOrientation(rot, orient)
                    val deg = ((Math.toDegrees(orient[0].toDouble()) + 360.0) % 360.0).toFloat()
                    azimuthDeg = deg
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sm != null) {
            acc?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
            mag?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        }
        onDispose { sm?.unregisterListener(listener) }
    }

    val cardinal = remember(azimuthDeg) {
        val dirs = arrayOf("U (N)", "TL (NE)", "T (E)", "TG (SE)", "S (S)", "BD (SW)", "B (W)", "BL (NW)")
        dirs[((azimuthDeg + 22.5f) / 45f).toInt() % 8]
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Kompas Digital & Waterpass", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("Fusi Accelerometer + Magnetometer real-time", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onDismiss) { Text("Tutup") }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Arah Kompas", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${azimuthDeg.roundToInt()}° $cardinal", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Kemiringan (Pitch / Roll)", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            String.format(Locale.US, "%.1f° / %.1f°", pitchDeg, rollDeg),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace
                        )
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
    var hasMicPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var micRunning by remember { mutableStateOf(false) }
    var micDb by remember { mutableStateOf("— dB") }
    var earpiecePlaying by remember { mutableStateOf(false) }
    var volUpCount by remember { mutableIntStateOf(0) }
    var volDownCount by remember { mutableIntStateOf(0) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMicPerm = granted
    }

    LaunchedEffect(micRunning, hasMicPerm) {
        if (!micRunning || !hasMicPerm) return@LaunchedEffect
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val sr = 16000
            val bufSize = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(2048)
            val rec = runCatching {
                AudioRecord(MediaRecorder.AudioSource.MIC, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize)
            }.getOrNull() ?: return@withContext
            val buf = ShortArray(bufSize / 2)
            try {
                rec.startRecording()
                while (micRunning) {
                    val read = rec.read(buf, 0, buf.size)
                    if (read > 0) {
                        var sum = 0.0
                        for (i in 0 until read) {
                            val v = buf[i].toDouble()
                            sum += v * v
                        }
                        val rms = sqrt(sum / read).coerceAtLeast(1.0)
                        val db = 20.0 * log10(rms / 32768.0) + 90.0
                        micDb = String.format(Locale.US, "%.1f dB", db.coerceIn(0.0, 110.0))
                    }
                }
            } finally {
                runCatching { rec.stop(); rec.release() }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { micRunning = false; onDismiss() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onPreviewKeyEvent { ev ->
                    if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                        when (ev.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_VOLUME_UP -> { volUpCount++; true }
                            KeyEvent.KEYCODE_VOLUME_DOWN -> { volDownCount++; true }
                            else -> false
                        }
                    } else false
                }
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Mikrofon, Earpiece & Tombol", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("Uji dB mikrofon, speaker telinga, & tombol Volume", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { micRunning = false; onDismiss() }) { Text("Tutup") }
            }

            // Mic meter
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Level Mikrofon Live", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(micDb, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                    }
                    Button(
                        onClick = {
                            if (!hasMicPerm) permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            else micRunning = !micRunning
                        },
                        shape = CircleShape
                    ) {
                        Text(if (!hasMicPerm) "Izin Mic" else if (micRunning) "Stop" else "Uji Mic", fontSize = 12.sp)
                    }
                }
            }

            // Earpiece test
            FilledTonalButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = !earpiecePlaying,
                onClick = {
                    earpiecePlaying = true
                    scope.launch(Dispatchers.IO) {
                        try {
                            playEarpieceTone()
                        } finally {
                            earpiecePlaying = false
                        }
                    }
                }
            ) {
                Text(if (earpiecePlaying) "Memutar nada di Earpiece..." else "Uji Speaker Telinga (Earpiece · 660 Hz)")
            }

            // Physical Volume keys
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Tes Tombol Fisik (Tekan Vol+ / Vol- sekarang)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "Volume Up: ${volUpCount}×  ·  Volume Down: ${volDownCount}×",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun playEarpieceTone() {
    val sampleRate = 44100
    val numFrames = sampleRate // 1 sec
    val pcm = ShortArray(numFrames)
    for (i in 0 until numFrames) {
        pcm[i] = (sin(2.0 * PI * 660.0 * i / sampleRate) * 10000.0).toInt().toShort()
    }
    runCatching {
        val minBuf = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(pcm.size * 2)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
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
        track.write(pcm, 0, pcm.size)
        track.play()
        Thread.sleep(1050L)
        track.stop()
        track.release()
    }
}
