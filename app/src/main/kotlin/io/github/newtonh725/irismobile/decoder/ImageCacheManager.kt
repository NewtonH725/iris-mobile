package io.github.newtonh725.irismobile.decoder

import android.graphics.Bitmap
import android.util.LruCache
import io.github.newtonh725.irismobile.core.cache.ThumbCacheKey
import io.github.newtonh725.irismobile.core.histogram.HistogramEngine
import io.github.newtonh725.irismobile.core.model.ExifInfo
import io.github.newtonh725.irismobile.core.model.PhotoAsset
import io.github.newtonh725.irismobile.core.model.RawPreviewIndex
import java.util.concurrent.ConcurrentHashMap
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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Dual dynamic-budget LRU cache + persistent WebP disk cache + LIFO viewport thumbnail queue +
 * 2-stage progressive Single View + predictive prefetcher:
 * - Full preview LRU: 25% of app heap (`maxMemory()`), clamped `[48 MB, 256 MB]`.
 * - Thumbnail LRU: 10% of app heap, clamped `[16 MB, 64 MB]` (`RGB_565`).
 * - [previewIndexMap]: reuses parsed [RawPreviewIndex] offsets between Grid and Single View.
 * - Hierarchical thumbnail lookup: RAM LRU -> [DiskThumbnailCache] -> Dual-Tier `THUMBNAIL` decode -> async disk write.
 * - 2-stage Single View: instant (`0-10 ms`) RAM/Disk thumbnail placeholder (`isProgressivePlaceholder = true`)
 *   while `FULL` decodes in background; spinner triggers only if no thumbnail exists and decode > 120 ms.
 */
class ImageCacheManager(
    private val decoder: AndroidImageDecoder,
    private val diskCache: DiskThumbnailCache? = null,
    private val onDiskCacheUpdated: (() -> Unit)? = null,
) {
    private val exceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + exceptionHandler)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val fullDispatcher = Dispatchers.IO.limitedParallelism(2)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val thumbDispatcher = Dispatchers.IO.limitedParallelism(2)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val diskWriteDispatcher = Dispatchers.IO.limitedParallelism(1)

    private val requestEpoch = AtomicLong(0L)
    private var activeSelectionJob: Job? = null
    private var activePrefetchJob: Job? = null
    private var activeMetadataJob: Job? = null
    @Volatile
    private var extendedMetadataEnabled: Boolean = false
    private val inFlightMutex = Mutex()
    private val inFlightFullJobs = HashMap<Long, CompletableDeferred<DecodedPhoto?>>()
    private val previewIndexMap = ConcurrentHashMap<Long, RawPreviewIndex>()

    // LIFO thumbnail decode queue for visible viewport priority
    private class ThumbRequest(
        val asset: PhotoAsset,
        val maxEdge: Int,
        val epoch: Long,
        val waiters: MutableList<kotlinx.coroutines.CancellableContinuation<Bitmap?>> = ArrayList(1),
    )

    private val thumbQueueLock = Any()
    private val thumbLifoQueue = ArrayDeque<ThumbRequest>()
    private val thumbSignal = Channel<Unit>(Channel.CONFLATED)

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

        repeat(2) {
            scope.launch(thumbDispatcher) {
                runThumbWorkerLoop()
            }
        }
    }

    fun getCachedFull(assetId: Long): DecodedPhoto? =
        fullCache.get(assetId)?.takeIf {
            !it.isProgressivePlaceholder && !it.bitmap.isRecycled && it.bitmap.width > 0 && it.bitmap.height > 0
        }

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
        thumbCache.get(thumbKey(assetId, maxEdge))?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }

    suspend fun getDiskCachedThumbnail(asset: PhotoAsset, maxEdge: Int): Bitmap? {
        getCachedThumbnail(asset.id, maxEdge)?.let { return it }
        val cache = diskCache ?: return null
        val diskKey = ThumbCacheKey.forAsset(asset) ?: return null
        return withContext(Dispatchers.IO) {
            getCachedThumbnail(asset.id, maxEdge)?.let { return@withContext it }
            val diskBmp = cache.get(diskKey) ?: return@withContext null
            putThumbSafely(thumbKey(asset.id, maxEdge), diskBmp)
            diskBmp
        }
    }

    fun setExtendedMetadataEnabled(enabled: Boolean, currentAsset: PhotoAsset?) {
        extendedMetadataEnabled = enabled
        if (enabled && currentAsset != null) {
            val current = _currentPhoto.value
            if (current != null &&
                current.assetId == currentAsset.id &&
                !current.isProgressivePlaceholder &&
                !current.isExtendedMetadataReady
            ) {
                scheduleExtendedMetadata(currentAsset, current, requestEpoch.get())
            }
        }
    }

    suspend fun getOrDecodeThumbnail(asset: PhotoAsset, maxEdge: Int): Bitmap? {
        val ramKey = thumbKey(asset.id, maxEdge)
        getCachedThumbnail(asset.id, maxEdge)?.let { return it }

        getCachedFull(asset.id)?.let { cachedFull ->
            val scaled = withContext(thumbDispatcher) {
                scaleBitmapInMemory(cachedFull.bitmap, maxEdge)
            }
            if (scaled != null) {
                putThumbSafely(ramKey, scaled)
                persistThumbAsync(asset, scaled)
                return scaled
            }
        }

        getDiskCachedThumbnail(asset, maxEdge)?.let { return it }

        val epochAtEnqueue = requestEpoch.get()
        return suspendCancellableCoroutine { cont ->
            val req: ThumbRequest
            synchronized(thumbQueueLock) {
                val existing = thumbLifoQueue.firstOrNull {
                    it.asset.id == asset.id && it.maxEdge == maxEdge && it.epoch == epochAtEnqueue
                }
                if (existing != null) {
                    thumbLifoQueue.remove(existing)
                    existing.waiters.add(cont)
                    thumbLifoQueue.addLast(existing)
                    req = existing
                } else {
                    req = ThumbRequest(asset, maxEdge, epochAtEnqueue).apply {
                        waiters.add(cont)
                    }
                    thumbLifoQueue.addLast(req)
                }
            }
            cont.invokeOnCancellation {
                synchronized(thumbQueueLock) {
                    req.waiters.remove(cont)
                    if (req.waiters.isEmpty()) {
                        thumbLifoQueue.remove(req)
                    }
                }
            }
            thumbSignal.trySend(Unit)
        }
    }

    private suspend fun runThumbWorkerLoop() {
        while (scope.isActive) {
            val req = popNextThumbRequest() ?: run {
                thumbSignal.receiveCatching().getOrNull() ?: break
                continue
            }
            val result = processThumbRequest(req)
            val waitersCopy = synchronized(thumbQueueLock) {
                req.waiters.toList().also { req.waiters.clear() }
            }
            for (w in waitersCopy) {
                if (w.isActive) {
                    w.resume(result)
                }
            }
        }
    }

    private fun popNextThumbRequest(): ThumbRequest? = synchronized(thumbQueueLock) {
        while (thumbLifoQueue.isNotEmpty()) {
            val candidate = thumbLifoQueue.removeLast()
            val hasActiveWaiter = candidate.waiters.any { it.isActive }
            if (hasActiveWaiter && candidate.epoch == requestEpoch.get()) {
                return candidate
            }
            for (w in candidate.waiters) {
                if (w.isActive) w.resume(null)
            }
            candidate.waiters.clear()
        }
        null
    }

    private fun processThumbRequest(req: ThumbRequest): Bitmap? {
        val ramKey = thumbKey(req.asset.id, req.maxEdge)
        getCachedThumbnail(req.asset.id, req.maxEdge)?.let { return it }

        val diskKey = ThumbCacheKey.forAsset(req.asset)
        if (diskKey != null && diskCache != null) {
            diskCache.get(diskKey)?.let { diskBmp ->
                putThumbSafely(ramKey, diskBmp)
                return diskBmp
            }
        }

        if (req.epoch != requestEpoch.get()) return null

        return try {
            val decoded = decoder.decodeThumbnail(
                asset = req.asset,
                maxEdge = req.maxEdge,
                cachedIndex = previewIndexMap[req.asset.id],
                onIndexResolved = { idx -> previewIndexMap[req.asset.id] = idx },
                isCancelled = {
                    req.epoch != requestEpoch.get() ||
                        synchronized(thumbQueueLock) { req.waiters.none { it.isActive } }
                },
            ) ?: return null
            if (req.epoch == requestEpoch.get()) {
                putThumbSafely(ramKey, decoded)
                persistThumbAsync(req.asset, decoded)
            }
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

    private fun persistThumbAsync(asset: PhotoAsset, bitmap: Bitmap) {
        val cache = diskCache ?: return
        val diskKey = ThumbCacheKey.forAsset(asset) ?: return
        scope.launch(diskWriteDispatcher) {
            cache.put(diskKey, bitmap)
            onDiskCacheUpdated?.invoke()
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

        // Stage 1 (0 ms): instant RAM thumbnail placeholder if available
        val ramThumb = getCachedThumbnail(target.id, AndroidImageDecoder.SHARED_THUMB_DECODE_EDGE)
        val hasImmediatePlaceholder = if (ramThumb != null) {
            _currentPhoto.value = makePlaceholderDecoded(target.id, ramThumb)
            true
        } else {
            false
        }

        _isDecodingSlow.value = false
        activeSelectionJob = scope.launch {
            var hasPlaceholder = hasImmediatePlaceholder

            // Stage 1b (1-3 ms): fast disk cache lookup before enabling spinner
            if (!hasPlaceholder && diskCache != null) {
                val diskThumb = getDiskCachedThumbnail(target, AndroidImageDecoder.SHARED_THUMB_DECODE_EDGE)
                if (diskThumb != null && requestEpoch.get() == epoch) {
                    _currentPhoto.value = makePlaceholderDecoded(target.id, diskThumb)
                    hasPlaceholder = true
                }
            }

            val slowTimerJob = if (!hasPlaceholder) {
                launch {
                    delay(SPINNER_THRESHOLD_MS)
                    if (requestEpoch.get() == epoch) {
                        _isDecodingSlow.value = true
                    }
                }
            } else {
                null
            }

            // Stage 2: background FULL preview decode
            val decoded = withContext(fullDispatcher) {
                decodeAndCacheFull(
                    asset = target,
                    includeExtended = !deferExtendedMetadata && extendedMetadataEnabled,
                    isCancelled = { requestEpoch.get() != epoch },
                )
            }

            slowTimerJob?.cancel()
            if (requestEpoch.get() == epoch) {
                _isDecodingSlow.value = false
                if (decoded != null) {
                    _currentPhoto.value = decoded
                    if (!deferExtendedMetadata && extendedMetadataEnabled && !decoded.isExtendedMetadataReady) {
                        scheduleExtendedMetadata(target, decoded, epoch)
                    }
                } else if (!hasPlaceholder) {
                    _currentPhoto.value = null
                    _decodeErrors.tryEmit("Errore decodifica ${target.stem}")
                } else {
                    _decodeErrors.tryEmit("Errore decodifica full-res ${target.stem}")
                }
                schedulePrefetch(assets, index, epoch)
            }
        }
    }

    private fun makePlaceholderDecoded(assetId: Long, thumb: Bitmap): DecodedPhoto =
        DecodedPhoto(
            assetId = assetId,
            bitmap = thumb,
            width = thumb.width,
            height = thumb.height,
            exif = ExifInfo(),
            histogram = HistogramEngine.computeFromArgb(IntArray(0)),
            sourceLabel = "Thumb-Placeholder",
            isExtendedMetadataReady = false,
            isProgressivePlaceholder = true,
        )

    fun hydrateExtendedMetadataIfNeeded(asset: PhotoAsset?) {
        if (!extendedMetadataEnabled || asset == null) return
        val current = _currentPhoto.value?.takeIf { it.assetId == asset.id && !it.isProgressivePlaceholder }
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
        getCachedFull(asset.id)?.let { return it }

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
            return getCachedFull(asset.id)
        }

        val deferred = ownDeferred ?: return null
        return try {
            val result = getCachedFull(asset.id)
                ?: decoder.decodeFull(
                    asset = asset,
                    includeHistogramAndRawExif = includeExtended,
                    cachedIndex = previewIndexMap[asset.id],
                    onIndexResolved = { idx -> previewIndexMap[asset.id] = idx },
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
        if (decoded.isProgressivePlaceholder) return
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
        synchronized(thumbQueueLock) {
            for (req in thumbLifoQueue) {
                for (w in req.waiters) {
                    if (w.isActive) w.resume(null)
                }
                req.waiters.clear()
            }
            thumbLifoQueue.clear()
        }
        _isDecodingSlow.value = false
        _currentPhoto.value = null
        fullCache.evictAll()
        thumbCache.evictAll()
        previewIndexMap.clear()
    }

    private fun scaleBitmapInMemory(source: Bitmap, maxEdge: Int): Bitmap? = runCatching {
        val longEdge = maxOf(source.width, source.height)
        if (longEdge <= maxEdge || longEdge <= 0) {
            return@runCatching source.copy(Bitmap.Config.RGB_565, false)
        }
        val ratio = maxEdge.toFloat() / longEdge.toFloat()
        val w = (source.width * ratio).toInt().coerceAtLeast(1)
        val h = (source.height * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, w, h, true)
        if (scaled.config != Bitmap.Config.RGB_565 && !scaled.hasAlpha()) {
            scaled.copy(Bitmap.Config.RGB_565, false)?.also {
                if (it !== scaled) scaled.recycle()
            } ?: scaled
        } else {
            scaled
        }
    }.getOrNull()

    fun dispose() {
        clear()
        thumbSignal.close()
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
