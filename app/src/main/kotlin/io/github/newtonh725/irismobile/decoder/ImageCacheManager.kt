package io.github.newtonh725.irismobile.decoder

import android.graphics.Bitmap
import android.util.LruCache
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Dual dynamic-budget LRU cache + multi-thread predictive prefetcher:
 * - Full preview LRU: ~30% of app heap (`maxMemory()`), capped at 512 MB.
 * - Thumbnail LRU: ~10% of app heap, capped at 96 MB.
 * - Epoch cancellation: every photo switch increments [requestEpoch] and cancels stale work.
 * - Predictive prefetch order for index `N`: `N+1 (100)`, `N+2 (80)`, `N+3 (60)`, `N-1 (50)`, `N-2 (30)`.
 * - Anti-flicker spinner threshold: [isDecodingSlow] turns true only after 120 ms.
 */
class ImageCacheManager(
    private val decoder: AndroidImageDecoder,
) {
    private val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + exceptionHandler)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val fullDispatcher = Dispatchers.IO.limitedParallelism(2)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val thumbDispatcher = Dispatchers.IO.limitedParallelism(2)

    private val requestEpoch = AtomicLong(0L)
    private var activeSelectionJob: Job? = null
    private var activePrefetchJob: Job? = null
    private val inFlightMutex = Mutex()
    private val inFlightFullIds = HashSet<Long>()

    private val fullCache: LruCache<Long, DecodedPhoto>
    private val thumbCache: LruCache<String, Bitmap>

    private val _currentPhoto = MutableStateFlow<DecodedPhoto?>(null)
    val currentPhoto: StateFlow<DecodedPhoto?> = _currentPhoto.asStateFlow()

    private val _isDecodingSlow = MutableStateFlow(false)
    val isDecodingSlow: StateFlow<Boolean> = _isDecodingSlow.asStateFlow()

    init {
        val maxHeapBytes = Runtime.getRuntime().maxMemory().coerceAtLeast(128L * 1024 * 1024)
        val fullBudgetKb = ((maxHeapBytes * 0.25).toLong()
            .coerceIn(48L * 1024 * 1024, 256L * 1024 * 1024) / 1024L).toInt()
        val thumbBudgetKb = ((maxHeapBytes * 0.10).toLong()
            .coerceIn(16L * 1024 * 1024, 64L * 1024 * 1024) / 1024L).toInt()

        fullCache = object : LruCache<Long, DecodedPhoto>(fullBudgetKb) {
            override fun sizeOf(key: Long, value: DecodedPhoto): Int =
                (value.bitmap.allocationByteCount / 1024).coerceAtLeast(1)
        }

        thumbCache = object : LruCache<String, Bitmap>(thumbBudgetKb) {
            override fun sizeOf(key: String, value: Bitmap): Int =
                (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    fun getCachedFull(assetId: Long): DecodedPhoto? = fullCache.get(assetId)

    fun getCachedThumbnail(assetId: Long, maxEdge: Int): Bitmap? =
        thumbCache.get(thumbKey(assetId, maxEdge))

    suspend fun getOrDecodeThumbnail(asset: PhotoAsset, maxEdge: Int): Bitmap? {
        val key = thumbKey(asset.id, maxEdge)
        thumbCache.get(key)?.let { return it }
        return withContext(thumbDispatcher) {
            thumbCache.get(key)?.let { return@withContext it }
            try {
                val decoded = decoder.decodeThumbnail(asset, maxEdge) ?: return@withContext null
                thumbCache.put(key, decoded)
                decoded
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: OutOfMemoryError) {
                thumbCache.evictAll()
                fullCache.trimToSize(fullCache.maxSize() / 2)
                System.gc()
                null
            } catch (_: Throwable) {
                null
            }
        }
    }

    fun selectPhoto(assets: List<PhotoAsset>, index: Int) {
        val epoch = requestEpoch.incrementAndGet()
        activeSelectionJob?.cancel()
        activePrefetchJob?.cancel()

        val target = assets.getOrNull(index)
        if (target == null) {
            _isDecodingSlow.value = false
            _currentPhoto.value = null
            return
        }

        val cached = fullCache.get(target.id)
        if (cached != null) {
            _isDecodingSlow.value = false
            _currentPhoto.value = cached
            schedulePrefetch(assets, index, epoch)
            return
        }

        _isDecodingSlow.value = false
        activeSelectionJob = scope.launch {
            val slowTimerJob = launch {
                delay(SPINNER_THRESHOLD_MS)
                if (requestEpoch.get() == epoch) {
                    _isDecodingSlow.value = true
                }
            }

            val decoded = withContext(fullDispatcher) {
                decodeAndCacheFull(target)
            }

            slowTimerJob.cancel()
            if (requestEpoch.get() == epoch) {
                _isDecodingSlow.value = false
                if (decoded != null) {
                    _currentPhoto.value = decoded
                }
                schedulePrefetch(assets, index, epoch)
            }
        }
    }

    private fun schedulePrefetch(assets: List<PhotoAsset>, index: Int, epoch: Long) {
        if (assets.size <= 1) return
        val targets = PREFETCH_PLAN
            .sortedByDescending { it.priority }
            .mapNotNull { spec ->
                val targetIndex = index + spec.offset
                assets.getOrNull(targetIndex)
            }
            .filter { fullCache.get(it.id) == null }

        if (targets.isEmpty()) return

        activePrefetchJob = scope.launch(fullDispatcher) {
            for (asset in targets) {
                if (requestEpoch.get() != epoch) break
                if (fullCache.get(asset.id) != null) continue
                decodeAndCacheFull(asset)
            }
        }
    }

    private suspend fun decodeAndCacheFull(asset: PhotoAsset): DecodedPhoto? {
        fullCache.get(asset.id)?.let { return it }
        val acquired = inFlightMutex.withLock {
            if (asset.id in inFlightFullIds) {
                false
            } else {
                inFlightFullIds.add(asset.id)
                true
            }
        }
        if (!acquired) {
            // Brief wait if another worker is already decoding the exact same asset
            delay(40)
            return fullCache.get(asset.id)
        }

        return try {
            fullCache.get(asset.id) ?: decoder.decodeFull(asset)?.also { decoded ->
                fullCache.put(asset.id, decoded)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: OutOfMemoryError) {
            thumbCache.evictAll()
            fullCache.trimToSize(fullCache.maxSize() / 2)
            System.gc()
            null
        } catch (_: Throwable) {
            null
        } finally {
            inFlightMutex.withLock {
                inFlightFullIds.remove(asset.id)
            }
        }
    }

    fun clear() {
        requestEpoch.incrementAndGet()
        activeSelectionJob?.cancel()
        activePrefetchJob?.cancel()
        _isDecodingSlow.value = false
        _currentPhoto.value = null
        fullCache.evictAll()
        thumbCache.evictAll()
    }

    fun dispose() {
        clear()
        scope.cancel()
    }

    private fun thumbKey(assetId: Long, maxEdge: Int): String = "${assetId}_$maxEdge"

    private data class PrefetchTarget(val offset: Int, val priority: Int)

    private companion object {
        private const val SPINNER_THRESHOLD_MS = 120L

        private val PREFETCH_PLAN = listOf(
            PrefetchTarget(offset = +1, priority = 100),
            PrefetchTarget(offset = +2, priority = 80),
            PrefetchTarget(offset = +3, priority = 60),
            PrefetchTarget(offset = -1, priority = 50),
            PrefetchTarget(offset = -2, priority = 30),
        )
    }
}
