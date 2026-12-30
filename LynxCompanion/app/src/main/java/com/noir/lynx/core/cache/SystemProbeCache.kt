package com.noir.lynx.core.cache

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Environment
import android.os.StatFs
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * MemInfoSnapshot — Lightweight Kotlin-parsed `/proc/meminfo` snapshot (zero root shell).
 */
data class MemInfoSnapshot(
    val totalKb: Long,
    val availableKb: Long,
    val freeKb: Long,
    val cachedKb: Long,
    val buffersKb: Long,
    val swapTotalKb: Long,
    val swapFreeKb: Long
) {
    val usedKb: Long get() = (totalKb - availableKb).coerceAtLeast(0L)
}

/**
 * SystemProbeCache — Thread-safe TTL cache for frequently repeated non-destructive
 * probes (`getprop`, `/proc/meminfo`, and `/data` StatFs).
 *
 * Cuts duplicate IPC / file I/O across Dashboard, Maintenance, Flasher, and Logs
 * without storing stale hardware state longer than each probe's safe TTL.
 */
object SystemProbeCache {
    private data class CacheEntry<T>(val value: T, val timestampMs: Long)

    private const val STATIC_PROP_TTL_MS = 10 * 60_000L
    private const val DEFAULT_PROP_TTL_MS = 30_000L
    private const val DEFAULT_MEMINFO_TTL_MS = 1_500L
    private const val DEFAULT_STATFS_TTL_MS = 3_000L
    private const val DEFAULT_ALL_PROPS_TTL_MS = 20_000L

    private val propCache = ConcurrentHashMap<String, CacheEntry<String>>()
    @Volatile private var allPropsLinesCache: CacheEntry<List<String>>? = null
    @Volatile private var allCodecInfosCache: Array<MediaCodecInfo>? = null
    @Volatile private var memInfoCache: CacheEntry<MemInfoSnapshot>? = null
    @Volatile private var dataFreeBytesCache: CacheEntry<Long>? = null
    @Volatile private var dataTotalBytesCache: CacheEntry<Long>? = null

    private val systemPropsGetMethod by lazy {
        runCatching {
            val clazz = Class.forName("android.os.SystemProperties")
            clazz.getMethod("get", String::class.java, String::class.java)
        }.getOrNull()
    }

    /**
     * Reads an Android system property directly via framework reflection with TTL caching.
     * Read-only `ro.*` properties stay cached longer than dynamic properties.
     */
    fun getProp(key: String, defaultValue: String = "", ttlMs: Long? = null, force: Boolean = false): String {
        if (key.isBlank()) return defaultValue
        val effectiveTtl = ttlMs ?: if (key.startsWith("ro.")) STATIC_PROP_TTL_MS else DEFAULT_PROP_TTL_MS
        val now = System.currentTimeMillis()
        if (!force) {
            val cached = propCache[key]
            if (cached != null && now - cached.timestampMs < effectiveTtl) {
                return cached.value
            }
        }
        val value = runCatching {
            (systemPropsGetMethod?.invoke(null, key, defaultValue) as? String) ?: defaultValue
        }.getOrDefault(defaultValue)
        propCache[key] = CacheEntry(value, now)
        return value
    }

    fun readMemInfo(ttlMs: Long = DEFAULT_MEMINFO_TTL_MS, force: Boolean = false): MemInfoSnapshot {
        val now = System.currentTimeMillis()
        val cached = memInfoCache
        if (!force && cached != null && now - cached.timestampMs < ttlMs) {
            return cached.value
        }
        var total = 0L
        var avail = -1L
        var free = 0L
        var cachedMem = 0L
        var buffers = 0L
        var swapTotal = 0L
        var swapFree = 0L
        runCatching {
            File("/proc/meminfo").forEachLine { line ->
                val parts = line.split(Regex("\\s+"))
                if (parts.size >= 2) {
                    val v = parts[1].toLongOrNull() ?: return@forEachLine
                    when (parts[0]) {
                        "MemTotal:" -> total = v
                        "MemAvailable:" -> avail = v
                        "MemFree:" -> free = v
                        "Cached:" -> cachedMem = v
                        "Buffers:" -> buffers = v
                        "SwapTotal:" -> swapTotal = v
                        "SwapFree:" -> swapFree = v
                    }
                }
            }
        }
        val effectiveAvail = if (avail >= 0L) avail else (free + cachedMem + buffers)
        val snap = MemInfoSnapshot(
            totalKb = total.coerceAtLeast(0L),
            availableKb = effectiveAvail.coerceAtLeast(0L),
            freeKb = free.coerceAtLeast(0L),
            cachedKb = cachedMem.coerceAtLeast(0L),
            buffersKb = buffers.coerceAtLeast(0L),
            swapTotalKb = swapTotal.coerceAtLeast(0L),
            swapFreeKb = swapFree.coerceAtLeast(0L)
        )
        memInfoCache = CacheEntry(snap, now)
        return snap
    }

    fun readDataStorageFreeBytes(ttlMs: Long = DEFAULT_STATFS_TTL_MS, force: Boolean = false): Long {
        val now = System.currentTimeMillis()
        val cached = dataFreeBytesCache
        if (!force && cached != null && now - cached.timestampMs < ttlMs) {
            return cached.value
        }
        val bytes = runCatching {
            StatFs(Environment.getDataDirectory().path).availableBytes
        }.getOrDefault(-1L)
        if (bytes >= 0L) {
            dataFreeBytesCache = CacheEntry(bytes, now)
        }
        return bytes
    }

    fun readDataStorageTotalBytes(ttlMs: Long = STATIC_PROP_TTL_MS, force: Boolean = false): Long {
        val now = System.currentTimeMillis()
        val cached = dataTotalBytesCache
        if (!force && cached != null && now - cached.timestampMs < ttlMs) {
            return cached.value
        }
        val bytes = runCatching {
            StatFs(Environment.getDataDirectory().path).totalBytes
        }.getOrDefault(-1L)
        if (bytes >= 0L) {
            dataTotalBytesCache = CacheEntry(bytes, now)
        }
        return bytes
    }

    /**
     * Shares a lossless raw `getprop` snapshot across System Properties & Device Info
     * for [ttlMs] to avoid duplicate full-table root dumps. Invalidated on prop writes.
     */
    fun readAllPropsLines(
        ttlMs: Long = DEFAULT_ALL_PROPS_TTL_MS,
        force: Boolean = false,
        loader: () -> List<String>
    ): List<String> {
        val now = System.currentTimeMillis()
        val cached = allPropsLinesCache
        if (!force && cached != null && cached.value.isNotEmpty() && now - cached.timestampMs < ttlMs) {
            return cached.value
        }
        val lines = loader()
        if (lines.isNotEmpty()) {
            allPropsLinesCache = CacheEntry(lines, now)
        }
        return lines
    }

    /**
     * Caches immutable `MediaCodecList(ALL_CODECS).codecInfos` once per process lifetime
     * so Video & Codec, Device Info, and HUD Screen Recorder reuse the exact same HAL inventory.
     */
    fun readAllCodecInfos(): Array<MediaCodecInfo> {
        allCodecInfosCache?.let { return it }
        val loaded = runCatching { MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos }
            .getOrDefault(emptyArray())
        if (loaded.isNotEmpty()) {
            allCodecInfosCache = loaded
        }
        return loaded
    }

    fun invalidateProp(key: String) {
        propCache.remove(key)
        allPropsLinesCache = null
    }

    fun invalidateAllProps() {
        allPropsLinesCache = null
        propCache.keys.removeIf { !it.startsWith("ro.") }
    }

    fun invalidateDynamic() {
        memInfoCache = null
        dataFreeBytesCache = null
        allPropsLinesCache = null
        propCache.keys.removeIf { !it.startsWith("ro.") }
    }

    fun clear() {
        propCache.clear()
        allPropsLinesCache = null
        allCodecInfosCache = null
        memInfoCache = null
        dataFreeBytesCache = null
        dataTotalBytesCache = null
    }
}
