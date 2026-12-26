package com.example.engine.core

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Debug
import java.io.File
import java.util.ArrayDeque
import java.util.LinkedHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * Hardware memory classification driving adaptive cache sizes, preview resolution,
 * undo history depth, and buffer pool limits so low-end devices stay responsive and OOM-free.
 */
enum class DeviceMemoryTier(val label: String) {
    LOW_RAM("Hemat RAM"),
    BALANCED("Seimbang"),
    HIGH("Tinggi")
}

data class AdaptiveBudget(
    val tier: DeviceMemoryTier,
    val previewMaxDimLive: Int,
    val previewMaxPixelsLive: Long,
    val previewMaxDimHq: Int,
    val previewMaxPixelsHq: Long,
    val maxWarmTabs: Int,
    val maxProxyCacheBytes: Long,
    val maxUndoDepth: Int,
    val maxBrushCacheBytes: Int,
    val maxBufferPoolBytes: Long,
    val maxTimelapseFrames: Int,
    val importMaxDim: Int,
    val importMaxPixels: Long,
    val maxRemoveContextDim: Int
)

data class PerformanceSnapshot(
    val tier: DeviceMemoryTier,
    val javaHeapUsedMb: Float,
    val javaHeapMaxMb: Float,
    val nativeHeapMb: Float,
    val proxyCacheBytes: Long,
    val proxyCacheEntries: Int,
    val bufferPoolBytes: Long,
    val bufferPoolHitRatePct: Int,
    val lastRenderMs: Long,
    val startupElapsedMs: Long
)

object AdaptiveResourceManager {
    private const val MB = 1024L * 1024L

    fun classifyTier(isLowRamDevice: Boolean, memoryClassMb: Int): DeviceMemoryTier = when {
        isLowRamDevice || memoryClassMb <= 192 -> DeviceMemoryTier.LOW_RAM
        memoryClassMb <= 384 -> DeviceMemoryTier.BALANCED
        else -> DeviceMemoryTier.HIGH
    }

    fun budgetForTier(tier: DeviceMemoryTier): AdaptiveBudget = when (tier) {
        DeviceMemoryTier.LOW_RAM -> AdaptiveBudget(
            tier = tier,
            previewMaxDimLive = 768,
            previewMaxPixelsLive = 750_000L,
            previewMaxDimHq = 1280,
            previewMaxPixelsHq = 1_800_000L,
            maxWarmTabs = 0,
            maxProxyCacheBytes = 12L * MB,
            maxUndoDepth = 8,
            maxBrushCacheBytes = 2 * 1024 * 1024,
            maxBufferPoolBytes = 8L * MB,
            maxTimelapseFrames = 16,
            importMaxDim = 1600,
            importMaxPixels = 4_000_000L,
            maxRemoveContextDim = 960
        )
        DeviceMemoryTier.BALANCED -> AdaptiveBudget(
            tier = tier,
            previewMaxDimLive = 960,
            previewMaxPixelsLive = 1_200_000L,
            previewMaxDimHq = 1600,
            previewMaxPixelsHq = 3_000_000L,
            maxWarmTabs = 1,
            maxProxyCacheBytes = 28L * MB,
            maxUndoDepth = 16,
            maxBrushCacheBytes = 4 * 1024 * 1024,
            maxBufferPoolBytes = 16L * MB,
            maxTimelapseFrames = 32,
            importMaxDim = 2048,
            importMaxPixels = 6_500_000L,
            maxRemoveContextDim = 1280
        )
        DeviceMemoryTier.HIGH -> AdaptiveBudget(
            tier = tier,
            previewMaxDimLive = 1024,
            previewMaxPixelsLive = 1_500_000L,
            previewMaxDimHq = 1920,
            previewMaxPixelsHq = 4_000_000L,
            maxWarmTabs = 2,
            maxProxyCacheBytes = 48L * MB,
            maxUndoDepth = 24,
            maxBrushCacheBytes = 8 * 1024 * 1024,
            maxBufferPoolBytes = 28L * MB,
            maxTimelapseFrames = 48,
            importMaxDim = 2560,
            importMaxPixels = 9_000_000L,
            maxRemoveContextDim = 1440
        )
    }

    fun resolveBudget(context: Context): AdaptiveBudget {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = am?.isLowRamDevice ?: false
        val runtimeMaxMb = (Runtime.getRuntime().maxMemory() / MB).toInt().coerceAtLeast(64)
        val memClassMb = am?.memoryClass?.coerceAtLeast(64) ?: runtimeMaxMb
        val effectiveMb = minOf(memClassMb, runtimeMaxMb)
        return budgetForTier(classifyTier(isLowRam, effectiveMb))
    }
}

/**
 * Thread-safe, byte-bounded primitive array pool eliminating multi-megabyte GC churn
 * during multi-layer compositing and mask evaluation.
 */
object BufferPool {
    @Volatile
    private var maxBytes: Long = 16L * 1024L * 1024L

    private val lock = Any()
    private val intBuckets = ArrayDeque<IntArray>()
    private val floatBuckets = ArrayDeque<FloatArray>()
    private var retainedBytes: Long = 0L

    private val hits = AtomicLong(0L)
    private val misses = AtomicLong(0L)

    fun configureMaxBytes(limitBytes: Long) {
        synchronized(lock) {
            maxBytes = limitBytes.coerceAtLeast(0L)
            trimLocked(maxBytes)
        }
    }

    fun acquireInt(minSize: Int, zeroFill: Boolean = false): IntArray {
        val target = minSize.coerceAtLeast(1)
        val reused: IntArray? = synchronized(lock) {
            var found: IntArray? = null
            val it = intBuckets.iterator()
            while (it.hasNext()) {
                val arr = it.next()
                if (arr.size >= target && arr.size <= target * 2L + 4096L) {
                    it.remove()
                    retainedBytes -= arr.size.toLong() * 4L
                    found = arr
                    break
                }
            }
            found
        }
        if (reused != null) {
            hits.incrementAndGet()
            if (zeroFill) reused.fill(0, 0, target)
            return reused
        }
        misses.incrementAndGet()
        return IntArray(target)
    }

    fun releaseInt(arr: IntArray?) {
        if (arr == null || arr.isEmpty()) return
        val bytes = arr.size.toLong() * 4L
        synchronized(lock) {
            if (bytes > maxBytes) return
            trimLocked(maxBytes - bytes)
            intBuckets.addFirst(arr)
            retainedBytes += bytes
        }
    }

    fun acquireFloat(minSize: Int, zeroFill: Boolean = false): FloatArray {
        val target = minSize.coerceAtLeast(1)
        val reused: FloatArray? = synchronized(lock) {
            var found: FloatArray? = null
            val it = floatBuckets.iterator()
            while (it.hasNext()) {
                val arr = it.next()
                if (arr.size >= target && arr.size <= target * 2L + 4096L) {
                    it.remove()
                    retainedBytes -= arr.size.toLong() * 4L
                    found = arr
                    break
                }
            }
            found
        }
        if (reused != null) {
            hits.incrementAndGet()
            if (zeroFill) reused.fill(0f, 0, target)
            return reused
        }
        misses.incrementAndGet()
        return FloatArray(target)
    }

    fun releaseFloat(arr: FloatArray?) {
        if (arr == null || arr.isEmpty()) return
        val bytes = arr.size.toLong() * 4L
        synchronized(lock) {
            if (bytes > maxBytes) return
            trimLocked(maxBytes - bytes)
            floatBuckets.addFirst(arr)
            retainedBytes += bytes
        }
    }

    fun trimTo(targetMaxBytes: Long) {
        synchronized(lock) {
            trimLocked(targetMaxBytes.coerceAtLeast(0L))
        }
    }

    fun clear() {
        synchronized(lock) {
            intBuckets.clear()
            floatBuckets.clear()
            retainedBytes = 0L
        }
    }

    fun currentRetainedBytes(): Long = synchronized(lock) { retainedBytes }

    fun hitRatePercent(): Int {
        val h = hits.get()
        val total = h + misses.get()
        if (total <= 0L) return 0
        return ((h * 100.0) / total.toDouble()).roundToInt().coerceIn(0, 100)
    }

    private fun trimLocked(limit: Long) {
        while (retainedBytes > limit && (intBuckets.isNotEmpty() || floatBuckets.isNotEmpty())) {
            if (intBuckets.isNotEmpty()) {
                val dropped = intBuckets.removeLast()
                retainedBytes -= dropped.size.toLong() * 4L
            } else if (floatBuckets.isNotEmpty()) {
                val dropped = floatBuckets.removeLast()
                retainedBytes -= dropped.size.toLong() * 4L
            }
        }
        if (retainedBytes < 0L) retainedBytes = 0L
    }
}

/**
 * Byte-bounded LRU cache for warm document preview bitmaps.
 * Drops least-recently-used entries automatically without force-recycling bitmaps
 * that a Compose frame may still be drawing.
 */
class BitmapByteLruCache(initialMaxBytes: Long) {
    @Volatile
    private var maxBytes: Long = initialMaxBytes.coerceAtLeast(0L)
    private var currentBytes: Long = 0L
    private val map = LinkedHashMap<String, Bitmap>(8, 0.75f, true)

    fun configureMaxBytes(limitBytes: Long) {
        synchronized(map) {
            maxBytes = limitBytes.coerceAtLeast(0L)
            trimLocked(maxBytes)
        }
    }

    fun get(key: String): Bitmap? = synchronized(map) {
        val bmp = map[key] ?: return null
        if (bmp.isRecycled) {
            removeLocked(key)
            return null
        }
        bmp
    }

    fun put(key: String, bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        val bytes = bitmapBytes(bitmap)
        synchronized(map) {
            if (map.containsKey(key)) {
                removeLocked(key)
            }
            if (maxBytes <= 0L || bytes > maxBytes) {
                return
            }
            trimLocked(maxBytes - bytes)
            map[key] = bitmap
            currentBytes += bytes
        }
    }

    fun remove(key: String): Bitmap? = synchronized(map) { removeLocked(key) }

    fun retainOnly(keepKey: String?) {
        synchronized(map) {
            val it = map.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                if (entry.key != keepKey) {
                    currentBytes -= bitmapBytes(entry.value)
                    it.remove()
                }
            }
            if (currentBytes < 0L) currentBytes = 0L
        }
    }

    fun clear() {
        synchronized(map) {
            map.clear()
            currentBytes = 0L
        }
    }

    fun sizeBytes(): Long = synchronized(map) { currentBytes }

    fun entryCount(): Int = synchronized(map) { map.size }

    private fun removeLocked(key: String): Bitmap? {
        val prev = map.remove(key) ?: return null
        currentBytes -= bitmapBytes(prev)
        if (currentBytes < 0L) currentBytes = 0L
        return prev
    }

    private fun trimLocked(limit: Long) {
        val it = map.entries.iterator()
        while (currentBytes > limit && it.hasNext()) {
            val entry = it.next()
            currentBytes -= bitmapBytes(entry.value)
            it.remove()
        }
        if (currentBytes < 0L) currentBytes = 0L
    }

    private fun bitmapBytes(bmp: Bitmap): Long =
        if (bmp.isRecycled) 0L else bmp.allocationByteCount.toLong().coerceAtLeast(bmp.byteCount.toLong())
}

/** Zero-polling, on-demand memory & performance snapshot collector. */
object PerformanceMonitor {
    @Volatile
    private var startupElapsedMs: Long = 0L

    fun recordStartupElapsedMs(elapsedMs: Long) {
        if (startupElapsedMs == 0L && elapsedMs > 0L) {
            startupElapsedMs = elapsedMs
        }
    }

    fun snapshot(
        tier: DeviceMemoryTier,
        proxyCache: BitmapByteLruCache,
        lastRenderMs: Long
    ): PerformanceSnapshot {
        val rt = Runtime.getRuntime()
        val usedBytes = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        val maxBytes = rt.maxMemory().coerceAtLeast(1L)
        val nativeBytes = runCatching { Debug.getNativeHeapAllocatedSize() }.getOrDefault(0L)
        val toMb = 1f / (1024f * 1024f)
        return PerformanceSnapshot(
            tier = tier,
            javaHeapUsedMb = usedBytes * toMb,
            javaHeapMaxMb = maxBytes * toMb,
            nativeHeapMb = nativeBytes * toMb,
            proxyCacheBytes = proxyCache.sizeBytes(),
            proxyCacheEntries = proxyCache.entryCount(),
            bufferPoolBytes = BufferPool.currentRetainedBytes(),
            bufferPoolHitRatePct = BufferPool.hitRatePercent(),
            lastRenderMs = lastRenderMs,
            startupElapsedMs = startupElapsedMs
        )
    }
}

/** Removes stale temporary cache files without touching saved user projects. */
object TempStorageCleaner {
    private const val DEFAULT_MAX_AGE_MS = 24L * 60L * 60L * 1000L

    fun cleanStaleTempFiles(
        cacheDir: File?,
        maxAgeMs: Long = DEFAULT_MAX_AGE_MS,
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        if (cacheDir == null || !cacheDir.exists() || !cacheDir.isDirectory) return 0
        var deleted = 0
        val entries = cacheDir.listFiles() ?: return 0
        for (f in entries) {
            val isTemp = f.name.endsWith(".tmp") || f.name.startsWith("kroma_tmp_")
            val isExpired = (nowMs - f.lastModified()) > maxAgeMs
            if (f.isFile && (isTemp || isExpired)) {
                if (runCatching { f.delete() }.getOrDefault(false)) deleted++
            }
        }
        return deleted
    }
}
