package io.github.newtonh725.irismobile.decoder

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock

data class ClearCacheResult(
    val deletedFiles: Int,
    val freedBytes: Long,
)

/**
 * Persistent WebP (`WEBP_LOSSY`, q=80) disk cache for `360 px` EXIF-oriented thumbnails
 * stored under `cacheDir/iris_thumbs/` with a 512 MB LRU budget, atomic `.tmp` + `renameTo`
 * writes, and throttled eviction (every 50 writes, trimming down to 85% of budget).
 */
class DiskThumbnailCache(
    cacheRootDir: File,
    private val maxBytes: Long = MAX_DISK_CACHE_BYTES,
    private val evictEveryNWrites: Int = EVICT_TRIGGER_WRITES,
) {
    constructor(context: Context) : this(context.cacheDir)

    private val thumbDir = File(cacheRootDir, CACHE_DIR_NAME)
    private val writeCounter = AtomicInteger(0)
    private val evictLock = ReentrantLock()

    fun get(key: String): Bitmap? {
        if (!isValidKey(key)) return null
        val file = File(thumbDir, "$key.webp")
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.RGB_565
                inMutable = false
            }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
            if (bmp != null) {
                runCatching { file.setLastModified(System.currentTimeMillis()) }
            } else {
                runCatching { file.delete() }
            }
            bmp
        }.getOrNull()
    }

    fun put(key: String, bitmap: Bitmap) {
        if (!isValidKey(key) || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
        val bytes = runCatching {
            ByteArrayOutputStream(24 * 1024).use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, WEBP_QUALITY, out)
                if (ok) out.toByteArray() else null
            }
        }.getOrNull() ?: return
        putBytes(key, bytes)
    }

    internal fun getBytes(key: String): ByteArray? {
        if (!isValidKey(key)) return null
        val file = File(thumbDir, "$key.webp")
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            val data = file.readBytes()
            runCatching { file.setLastModified(System.currentTimeMillis()) }
            data
        }.getOrNull()
    }

    internal fun putBytes(key: String, bytes: ByteArray): Boolean {
        if (!isValidKey(key) || bytes.isEmpty()) return false
        val written = runCatching {
            if (!thumbDir.exists()) {
                thumbDir.mkdirs()
            }
            val targetFile = File(thumbDir, "$key.webp")
            val tmpFile = File(thumbDir, ".$key.tmp")
            FileOutputStream(tmpFile).use { fos ->
                fos.write(bytes)
                fos.flush()
            }
            if (!tmpFile.renameTo(targetFile)) {
                FileOutputStream(targetFile).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                }
                tmpFile.delete()
            }
            true
        }.getOrDefault(false)

        if (written && evictEveryNWrites > 0) {
            val count = writeCounter.incrementAndGet()
            if (count % evictEveryNWrites == 0) {
                evictIfNeeded()
            }
        }
        return written
    }

    internal fun evictIfNeeded() {
        if (!evictLock.tryLock()) return
        try {
            if (!thumbDir.exists() || !thumbDir.isDirectory) return
            val allFiles = thumbDir.listFiles() ?: return
            val now = System.currentTimeMillis()
            val cacheFiles = ArrayList<File>(allFiles.size)
            var totalBytes = 0L

            for (f in allFiles) {
                if (!f.isFile) continue
                if (f.name.endsWith(".tmp")) {
                    if (now - f.lastModified() > STALE_TMP_MS) {
                        runCatching { f.delete() }
                    }
                    continue
                }
                cacheFiles += f
                totalBytes += f.length()
            }

            if (totalBytes <= maxBytes) return

            val targetBytes = (maxBytes * EVICT_TARGET_RATIO).toLong()
            cacheFiles.sortBy { it.lastModified() }
            for (f in cacheFiles) {
                if (totalBytes <= targetBytes) break
                val len = f.length()
                if (runCatching { f.delete() }.getOrDefault(false)) {
                    totalBytes = (totalBytes - len).coerceAtLeast(0L)
                }
            }
        } finally {
            evictLock.unlock()
        }
    }

    fun totalSizeBytes(): Long = runCatching {
        if (!thumbDir.exists() || !thumbDir.isDirectory) return 0L
        var sum = 0L
        thumbDir.listFiles()?.forEach { f ->
            if (f.isFile && !f.name.endsWith(".tmp")) {
                sum += f.length()
            }
        }
        sum
    }.getOrDefault(0L)

    fun clearAll(): ClearCacheResult {
        evictLock.lock()
        return try {
            if (!thumbDir.exists() || !thumbDir.isDirectory) {
                return ClearCacheResult(deletedFiles = 0, freedBytes = 0L)
            }
            var deleted = 0
            var freed = 0L
            thumbDir.listFiles()?.forEach { f ->
                if (f.isFile) {
                    val len = f.length()
                    if (runCatching { f.delete() }.getOrDefault(false)) {
                        if (!f.name.endsWith(".tmp")) {
                            deleted++
                            freed += len
                        }
                    }
                }
            }
            writeCounter.set(0)
            ClearCacheResult(deletedFiles = deleted, freedBytes = freed)
        } finally {
            evictLock.unlock()
        }
    }

    private fun isValidKey(key: String): Boolean = KEY_REGEX.matches(key)

    companion object {
        const val CACHE_DIR_NAME = "iris_thumbs"
        const val MAX_DISK_CACHE_BYTES: Long = 512L * 1024L * 1024L
        const val EVICT_TRIGGER_WRITES: Int = 50
        private const val EVICT_TARGET_RATIO: Double = 0.85
        private const val WEBP_QUALITY: Int = 80
        private const val STALE_TMP_MS: Long = 60_000L
        private val KEY_REGEX = Regex("^[0-9a-fA-F_-]{8,128}$")
    }
}
