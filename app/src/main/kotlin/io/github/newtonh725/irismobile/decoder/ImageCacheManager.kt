package io.github.newtonh725.irismobile.decoder

import android.graphics.Bitmap
import android.util.LruCache
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Dual dynamic-budget LRU cache + multi-thread predictive prefetcher:
 * - Full preview LRU: 25% of app heap (`maxMemory()`), clamped `[48 MB, 256 MB]`.
 * - Thumbnail LRU: 10% of app heap, clamped `[16 MB, 64 MB]`.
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
    private var activeMetadataJob: Job? = null
    @Volatile
    private var extendedMetadataEnabled: Boolean = false
    private val inFlightMutex = Mutex()
    private val inFlightFullJobs = HashMap<Long, CompletableDeferred<DecodedPhoto?>>()

    private val fullCache: LruCache<Long, DecodedPhoto>
    private val thumbCache: LruCache<String, Bitmap>

    private val _currentPhoto = MutableStateFlow<DecodedPhoto?>(null)
    val currentPhoto: StateFlow<DecodedPhoto?> = _currentPhoto.asStateFlow()

    private val _isDecodingSlow = MutableStateFlow(false)
    val isDecodingSlow: StateFlow<Boolean> = _isDecodingSlow.asStateFlow()

    private val _decodeErrors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val decodeErrors: SharedFlow<String> = _decodeErrors.asSharedFlow()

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

    fun getCachedFull(assetId: Long): DecodedPhoto? =
        fullCache.get(assetId)?.takeIf { !it.bitmap.isRecycled && it.bitmap.width > 0 && it.bitmap.height > 0 }

    suspend fun getOrDecodeFullPreview(asset: PhotoAsset): DecodedPhoto? {
        getCachedFull(asset.id)?.let { return it }
        return withContext(fullDispatcher) {
            decodeAndCacheFull(
                asset = asset,
                includeExtended = false,
                isCancelled = { false },
            )
        }
    }

    fun getCachedThumbnail(assetId: Long, maxEdge: Int): Bitmap? =
        thumbCache.get(thumbKey(assetId, maxEdge))

    fun setExtendedMetadataEnabled(enabled: Boolean, currentAsset: PhotoAsset?) {
        extendedMetadataEnabled = enabled
        if (enabled && currentAsset != null) {
            val current = _currentPhoto.value
            if (current != null && current.assetId == currentAsset.id && !current.isExtendedMetadataReady) {
                scheduleExtendedMetadata(currentAsset, current, requestEpoch.get())
            }
        }
    }

    suspend fun getOrDecodeThumbnail(asset: PhotoAsset, maxEdge: Int): Bitmap? {
        val key = thumbKey(asset.id, maxEdge)
        thumbCache.get(key)?.let { return it }

        return withContext(thumbDispatcher) {
            thumbCache.get(key)?.let { return@withContext it }

            fullCache.get(asset.id)?.let { cachedFull ->
                if (!cachedFull.bitmap.isRecycled && cachedFull.bitmap.width > 0 && cachedFull.bitmap.height > 0) {
                    val scaled = scaleBitmapInMemory(cachedFull.bitmap, maxEdge)
                    if (scaled != null) {
                        putThumbSafely(key, scaled)
                        return@withContext scaled
                    }
                }
            }

            try {
                val decoded = decoder.decodeThumbnail(asset, maxEdge) ?: return@withContext null
                putThumbSafely(key, decoded)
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

    fun selectPhoto(
        assets: List<PhotoAsset>,
        index: Int,
        deferExtendedMetadata: Boolean = false,
    ) {
        val epoch = requestEpoch.incrementAndGet()
        activeSelectionJob?.cancel()
        activePrefetchJob?.cancel()
        activeMetadataJob?.cancel()

        val target = assets.getOrNull(index)
        if (target == null) {
            _isDecodingSlow.value = false
            _currentPhoto.value = null
            return
        }

        val cached = getCachedFull(target.id)
        if (cached != null) {
            _isDecodingSlow.value = false
            _currentPhoto.value = cached
            if (!deferExtendedMetadata && extendedMetadataEnabled && !cached.isExtendedMetadataReady) {
                scheduleExtendedMetadata(target, cached, epoch)
            }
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
                decodeAndCacheFull(
                    asset = target,
                    includeExtended = !deferExtendedMetadata && extendedMetadataEnabled,
                    isCancelled = { requestEpoch.get() != epoch },
                )
            }

            slowTimerJob.cancel()
            if (requestEpoch.get() == epoch) {
                _isDecodingSlow.value = false
                if (decoded != null) {
                    _currentPhoto.value = decoded
                    if (!deferExtendedMetadata && extendedMetadataEnabled && !decoded.isExtendedMetadataReady) {
                        scheduleExtendedMetadata(target, decoded, epoch)
                    }
                } else {
                    _currentPhoto.value = null
                    _decodeErrors.tryEmit("Errore decodifica ${target.stem}")
                }
                schedulePrefetch(assets, index, epoch)
            }
        }
    }

    fun hydrateExtendedMetadataIfNeeded(asset: PhotoAsset?) {
        if (!extendedMetadataEnabled || asset == null) return
        val current = _currentPhoto.value?.takeIf { it.assetId == asset.id }
            ?: getCachedFull(asset.id)
            ?: return
        if (!current.isExtendedMetadataReady) {
            scheduleExtendedMetadata(asset, current, requestEpoch.get())
        }
    }

    private fun scheduleExtendedMetadata(asset: PhotoAsset, decoded: DecodedPhoto, epoch: Long) {
        activeMetadataJob?.cancel()
        activeMetadataJob = scope.launch(fullDispatcher) {
            if (requestEpoch.get() != epoch) return@launch
            val enriched = decoder.populateHistogramAndExtendedExif(asset, decoded)
            if (requestEpoch.get() == epoch) {
                putFullSafely(asset.id, enriched)
                if (_currentPhoto.value?.assetId == asset.id) {
                    _currentPhoto.value = enriched
                }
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
            .distinctBy { it.id }
            .filter { fullCache.get(it.id) == null }

        if (targets.isEmpty()) return

        activePrefetchJob = scope.launch(fullDispatcher) {
            delay(PREFETCH_DEBOUNCE_MS)
            if (requestEpoch.get() != epoch) return@launch
            targets.map { asset ->
                async(fullDispatcher) {
                    if (requestEpoch.get() != epoch) return@async
                    if (fullCache.get(asset.id) != null) return@async
                    decodeAndCacheFull(
                        asset = asset,
                        includeExtended = false,
                        isCancelled = { requestEpoch.get() != epoch },
                    )
                }
            }.awaitAll()
        }
    }

    private suspend fun decodeAndCacheFull(
        asset: PhotoAsset,
        includeExtended: Boolean,
        isCancelled: () -> Boolean,
    ): DecodedPhoto? {
        if (isCancelled()) return null
        fullCache.get(asset.id)?.let { return it }

        var existingInFlight: CompletableDeferred<DecodedPhoto?>? = null
        var ownDeferred: CompletableDeferred<DecodedPhoto?>? = null
        inFlightMutex.withLock {
            val existing = inFlightFullJobs[asset.id]
            if (existing != null) {
                existingInFlight = existing
            } else {
                val created = CompletableDeferred<DecodedPhoto?>()
                inFlightFullJobs[asset.id] = created
                ownDeferred = created
            }
        }

        if (existingInFlight != null) {
            val joined = runCatching { existingInFlight.await() }.getOrNull()
            if (joined != null && !joined.bitmap.isRecycled) {
                return joined
            }
            if (isCancelled()) return null
            return fullCache.get(asset.id)
        }

        val deferred = ownDeferred ?: return null
        return try {
            val result = fullCache.get(asset.id)
                ?: decoder.decodeFull(
                    asset = asset,
                    includeHistogramAndRawExif = includeExtended,
                    isCancelled = isCancelled,
                )?.also { decoded ->
                    if (!isCancelled()) {
                        putFullSafely(asset.id, decoded)
                    }
                }
            deferred.complete(result)
            result
        } catch (ce: CancellationException) {
            deferred.complete(null)
            throw ce
        } catch (_: OutOfMemoryError) {
            thumbCache.evictAll()
            fullCache.trimToSize(fullCache.maxSize() / 2)
            System.gc()
            deferred.complete(null)
            null
        } catch (_: Throwable) {
            deferred.complete(null)
            null
        } finally {
            inFlightMutex.withLock {
                if (inFlightFullJobs[asset.id] === deferred) {
                    inFlightFullJobs.remove(asset.id)
                }
            }
        }
    }

    private fun putFullSafely(assetId: Long, decoded: DecodedPhoto) {
        val sizeKb = (decoded.bitmap.allocationByteCount / 1024).coerceAtLeast(1)
        if (sizeKb <= fullCache.maxSize()) {
            fullCache.put(assetId, decoded)
        }
    }

    private fun putThumbSafely(key: String, bitmap: Bitmap) {
        val sizeKb = (bitmap.allocationByteCount / 1024).coerceAtLeast(1)
        if (sizeKb <= thumbCache.maxSize()) {
            thumbCache.put(key, bitmap)
        }
    }

    fun clear() {
        requestEpoch.incrementAndGet()
        activeSelectionJob?.cancel()
        activePrefetchJob?.cancel()
        activeMetadataJob?.cancel()
        _isDecodingSlow.value = false
        _currentPhoto.value = null
        fullCache.evictAll()
        thumbCache.evictAll()
    }

    private fun scaleBitmapInMemory(source: Bitmap, maxEdge: Int): Bitmap? = runCatching {
        val longEdge = maxOf(source.width, source.height)
        if (longEdge <= maxEdge || longEdge <= 0) {
            return@runCatching source.copy(Bitmap.Config.ARGB_8888, false)
        }
        val ratio = maxEdge.toFloat() / longEdge.toFloat()
        val w = (source.width * ratio).toInt().coerceAtLeast(1)
        val h = (source.height * ratio).toInt().coerceAtLeast(1)
        Bitmap.createScaledBitmap(source, w, h, true)
    }.getOrNull()

    fun dispose() {
        clear()
        scope.cancel()
    }

    private fun thumbKey(assetId: Long, maxEdge: Int): String = "${assetId}_$maxEdge"

    private data class PrefetchTarget(val offset: Int, val priority: Int)

    private companion object {
        private const val SPINNER_THRESHOLD_MS = 120L
        private const val PREFETCH_DEBOUNCE_MS = 10L

        private val PREFETCH_PLAN = listOf(
            PrefetchTarget(offset = +1, priority = 100),
            PrefetchTarget(offset = +2, priority = 80),
            PrefetchTarget(offset = +3, priority = 60),
            PrefetchTarget(offset = -1, priority = 50),
            PrefetchTarget(offset = -2, priority = 30),
        )
    }
}
