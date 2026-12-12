package io.github.newtonh725.irismobile

import io.github.newtonh725.irismobile.core.cache.ThumbCacheKey
import io.github.newtonh725.irismobile.decoder.DiskThumbnailCache
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiskThumbnailCacheTest {
    @Test
    fun putGetAndClearAllWorkAtomically() {
        val tempRoot = Files.createTempDirectory("iris_disk_cache_test").toFile()
        try {
            val cache = DiskThumbnailCache(cacheRootDir = tempRoot, maxBytes = 1024 * 1024, evictEveryNWrites = 10)
            val key1 = ThumbCacheKey.build("/sd/L1000001.DNG", 85_000_000L, 100L)
            val key2 = ThumbCacheKey.build("/sd/L1000002.DNG", 85_000_000L, 101L)
            val payload1 = ByteArray(4096) { 0x2A }
            val payload2 = ByteArray(2048) { 0x55 }

            assertTrue(cache.putBytes(key1, payload1))
            assertTrue(cache.putBytes(key2, payload2))
            assertEquals(4096L + 2048L, cache.totalSizeBytes())

            val read1 = cache.getBytes(key1)
            assertNotNull(read1)
            assertArrayEquals(payload1, read1)

            val cleared = cache.clearAll()
            assertEquals(2, cleared.deletedFiles)
            assertEquals(4096L + 2048L, cleared.freedBytes)
            assertEquals(0L, cache.totalSizeBytes())
            assertNull(cache.getBytes(key1))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun lruEvictionTrimsOldestEntriesToUnder85PercentBudget() {
        val tempRoot = Files.createTempDirectory("iris_disk_cache_lru").toFile()
        try {
            // Budget = 10 KB, trigger eviction every 5 writes -> 85% target = 8.5 KB
            val cache = DiskThumbnailCache(cacheRootDir = tempRoot, maxBytes = 10_000L, evictEveryNWrites = 5)
            val thumbDir = File(tempRoot, DiskThumbnailCache.CACHE_DIR_NAME)

            val keys = (1..5).map { idx ->
                ThumbCacheKey.build("/sd/IMG_$idx.DNG", 50_000_000L, idx.toLong())
            }

            for ((idx, key) in keys.withIndex()) {
                val data = ByteArray(3_000) { idx.toByte() }
                assertTrue(cache.putBytes(key, data))
                // Assign strictly increasing timestamps so eviction order is deterministic
                File(thumbDir, "$key.webp").setLastModified(1_000_000L + idx * 10_000L)
            }

            // Trigger eviction explicitly after setting distinct timestamps (and verify <= 85%)
            cache.evictIfNeeded()
            assertTrue("Expected totalSize <= 8500, got ${cache.totalSizeBytes()}", cache.totalSizeBytes() <= 8_500L)
            // Oldest keys (0, 1, 2) evicted to bring 15 KB -> 6 KB (<= 8.5 KB); newest keys survive
            assertNull(cache.getBytes(keys[0]))
            assertNull(cache.getBytes(keys[1]))
            assertNull(cache.getBytes(keys[2]))
            assertNotNull(cache.getBytes(keys[3]))
            assertNotNull(cache.getBytes(keys[4]))
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
