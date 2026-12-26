package com.example

import android.graphics.Bitmap
import com.example.engine.core.AdaptiveResourceManager
import com.example.engine.core.BitmapByteLruCache
import com.example.engine.core.BufferPool
import com.example.engine.core.DeviceMemoryTier
import com.example.engine.core.PerformanceMonitor
import com.example.engine.core.TempStorageCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ResourceEfficiencyTest {

    @Test
    fun classifyTierAndBudgetScaleForLowRamDevices() {
        assertEquals(DeviceMemoryTier.LOW_RAM, AdaptiveResourceManager.classifyTier(isLowRamDevice = true, memoryClassMb = 512))
        assertEquals(DeviceMemoryTier.LOW_RAM, AdaptiveResourceManager.classifyTier(isLowRamDevice = false, memoryClassMb = 192))
        assertEquals(DeviceMemoryTier.BALANCED, AdaptiveResourceManager.classifyTier(isLowRamDevice = false, memoryClassMb = 256))
        assertEquals(DeviceMemoryTier.HIGH, AdaptiveResourceManager.classifyTier(isLowRamDevice = false, memoryClassMb = 512))

        val low = AdaptiveResourceManager.budgetForTier(DeviceMemoryTier.LOW_RAM)
        val balanced = AdaptiveResourceManager.budgetForTier(DeviceMemoryTier.BALANCED)
        val high = AdaptiveResourceManager.budgetForTier(DeviceMemoryTier.HIGH)

        assertTrue(low.maxProxyCacheBytes < balanced.maxProxyCacheBytes)
        assertTrue(balanced.maxProxyCacheBytes < high.maxProxyCacheBytes)
        assertTrue(low.maxUndoDepth < balanced.maxUndoDepth)
        assertTrue(balanced.maxUndoDepth < high.maxUndoDepth)
        assertTrue(low.maxBufferPoolBytes < high.maxBufferPoolBytes)
        assertEquals(0, low.maxWarmTabs)
        assertTrue(high.maxWarmTabs >= 2)
    }

    @Test
    fun bufferPoolReusesArraysEnforcesByteCapAndTrims() {
        BufferPool.clear()
        BufferPool.configureMaxBytes(16L * 1024L) // 16 KB cap

        val a = BufferPool.acquireInt(1024) // 4 KB
        BufferPool.releaseInt(a)
        assertEquals(4096L, BufferPool.currentRetainedBytes())

        val b = BufferPool.acquireInt(1024, zeroFill = true)
        assertSame(a, b)
        assertTrue(BufferPool.hitRatePercent() > 0)

        val oversized = BufferPool.acquireInt(8192) // 32 KB > cap
        BufferPool.releaseInt(oversized)
        assertEquals(0L, BufferPool.currentRetainedBytes())

        val f1 = BufferPool.acquireFloat(1024) // 4 KB
        BufferPool.releaseFloat(f1)
        assertEquals(4096L, BufferPool.currentRetainedBytes())

        BufferPool.trimTo(0L)
        assertEquals(0L, BufferPool.currentRetainedBytes())
        BufferPool.clear()
    }

    @Test
    fun bitmapByteLruCacheEvictsLeastRecentlyUsedAndRespectsCap() {
        // Each 64x64 ARGB_8888 bitmap = 16,384 bytes
        val bmp1 = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val bmp2 = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val bmp3 = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val singleBytes = bmp1.allocationByteCount.toLong().coerceAtLeast(bmp1.byteCount.toLong())

        val cache = BitmapByteLruCache(singleBytes * 2L)
        cache.put("a", bmp1)
        cache.put("b", bmp2)
        assertEquals(2, cache.entryCount())

        // Touch "a" so "b" becomes LRU
        assertNotNull(cache.get("a"))
        cache.put("c", bmp3)

        assertEquals(2, cache.entryCount())
        assertNotNull(cache.get("a"))
        assertNull(cache.get("b"))
        assertNotNull(cache.get("c"))
        assertTrue(cache.sizeBytes() <= singleBytes * 2L)

        cache.retainOnly("c")
        assertEquals(1, cache.entryCount())
        assertNull(cache.get("a"))
        assertNotNull(cache.get("c"))

        val snap = PerformanceMonitor.snapshot(DeviceMemoryTier.LOW_RAM, cache, lastRenderMs = 12L)
        assertEquals(DeviceMemoryTier.LOW_RAM, snap.tier)
        assertEquals(1, snap.proxyCacheEntries)
        assertEquals(12L, snap.lastRenderMs)

        cache.clear()
        assertEquals(0L, cache.sizeBytes())
    }

    @Test
    fun tempStorageCleanerDeletesTempAndExpiredFilesOnly() {
        val dir = Files.createTempDirectory("kroma_cache_test").toFile()
        try {
            val now = 1_000_000_000L
            val maxAge = 10_000L

            val fresh = File(dir, "keep_fresh.png").apply {
                writeText("ok")
                setLastModified(now - 1_000L)
            }
            val tmpSuffix = File(dir, "export.tmp").apply {
                writeText("tmp")
                setLastModified(now - 500L)
            }
            val tmpPrefix = File(dir, "kroma_tmp_123.bin").apply {
                writeText("tmp")
                setLastModified(now - 500L)
            }
            val expired = File(dir, "old_preview.png").apply {
                writeText("old")
                setLastModified(now - 50_000L)
            }

            val deleted = TempStorageCleaner.cleanStaleTempFiles(dir, maxAgeMs = maxAge, nowMs = now)
            assertEquals(3, deleted)
            assertTrue(fresh.exists())
            assertFalse(tmpSuffix.exists())
            assertFalse(tmpPrefix.exists())
            assertFalse(expired.exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
