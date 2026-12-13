package io.github.newtonh725.irismobile.ui.canvas

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Stable
class IrisCanvasController {
    private var ownScale by mutableFloatStateOf(1f)
    private var ownFitScale by mutableFloatStateOf(1f)
    private var ownOffset by mutableStateOf(Offset.Zero)
    private var ownIsHoldZoomActive by mutableStateOf(false)

    private var activeAssetId: Long? = null
    private var activeDelegate by mutableStateOf<IrisCanvasController?>(null)
    private val pageControllers = LinkedHashMap<Long, IrisCanvasController>()

    var lastHoverPosition by mutableStateOf<Offset?>(null)
        internal set

    private var rawPinchScale: Float = 1f
    private var viewportW: Float = 0f
    private var viewportH: Float = 0f
    private var imageW: Float = 0f
    private var imageH: Float = 0f

    val scale: Float
        get() = activeDelegate?.scale ?: ownScale

    val fitScale: Float
        get() = activeDelegate?.fitScale ?: ownFitScale

    val offset: Offset
        get() = activeDelegate?.offset ?: ownOffset

    val isHoldZoomActive: Boolean
        get() = activeDelegate?.isHoldZoomActive ?: ownIsHoldZoomActive

    val minZoom: Float
        get() = fitScale

    val maxZoom: Float
        get() = maxOf(8.0f, fitScale * 1.5f)

    val isFitMode: Boolean
        get() = abs(scale - fitScale) <= fitScale * 0.015f

    /**
     * Returns (or creates) the isolated [IrisCanvasController] for [assetId], keeping per-page
     * zoom/pan hoisted above adaptive layout switches (portrait <-> landscape / phone <-> tablet).
     */
    fun forAsset(assetId: Long): IrisCanvasController {
        val existing = pageControllers[assetId]
        if (existing != null) return existing
        val created = IrisCanvasController()
        pageControllers[assetId] = created
        return created
    }

    fun bindActiveAsset(assetId: Long) {
        activeAssetId = assetId
        activeDelegate = forAsset(assetId)
    }

    fun onSettledAsset(assetId: Long) {
        bindActiveAsset(assetId)
        for ((id, ctrl) in pageControllers) {
            if (id != assetId) {
                ctrl.resetToFit()
            }
        }
        if (pageControllers.size > MAX_CACHED_PAGE_CONTROLLERS) {
            val iterator = pageControllers.entries.iterator()
            while (iterator.hasNext() && pageControllers.size > MAX_CACHED_PAGE_CONTROLLERS) {
                val entry = iterator.next()
                if (entry.key != assetId) {
                    iterator.remove()
                }
            }
        }
    }

    fun isAtLeftEdge(tolerancePx: Float = 2f): Boolean {
        val delegate = activeDelegate
        if (delegate != null) return delegate.isAtLeftEdge(tolerancePx)
        if (isFitMode || viewportW <= 0f || imageW <= 0f) return true
        val maxDx = max(0f, (imageW * ownScale) / 2f - viewportW / 2f)
        return maxDx <= tolerancePx || ownOffset.x >= maxDx - tolerancePx
    }

    fun isAtRightEdge(tolerancePx: Float = 2f): Boolean {
        val delegate = activeDelegate
        if (delegate != null) return delegate.isAtRightEdge(tolerancePx)
        if (isFitMode || viewportW <= 0f || imageW <= 0f) return true
        val maxDx = max(0f, (imageW * ownScale) / 2f - viewportW / 2f)
        return maxDx <= tolerancePx || ownOffset.x <= -maxDx + tolerancePx
    }

    internal fun updateGeometry(vpW: Float, vpH: Float, imgW: Float, imgH: Float, resetToFit: Boolean) {
        viewportW = vpW
        viewportH = vpH
        imageW = imgW
        imageH = imgH
        if (vpW > 0f && vpH > 0f && imgW > 0f && imgH > 0f) {
            val newFit = min(vpW / imgW, vpH / imgH).coerceAtLeast(0.01f)
            val wasFit = isFitMode || resetToFit
            ownFitScale = newFit
            if (wasFit) {
                ownScale = newFit
                rawPinchScale = newFit
                ownOffset = Offset.Zero
            } else {
                ownScale = ownScale.coerceIn(newFit, maxZoom)
                ownOffset = clampOffset(ownOffset, ownScale)
            }
        }
    }

    fun resetToFit() {
        val delegate = activeDelegate
        if (delegate != null) {
            delegate.resetToFit()
            return
        }
        ownIsHoldZoomActive = false
        ownScale = ownFitScale
        rawPinchScale = ownFitScale
        ownOffset = Offset.Zero
    }

    fun toggleFitAndOneToOne(focalPoint: Offset? = null) {
        val delegate = activeDelegate
        if (delegate != null) {
            delegate.toggleFitAndOneToOne(focalPoint)
            return
        }
        ownIsHoldZoomActive = false
        if (isFitMode) {
            val target = 1.0f.coerceIn(minZoom, maxZoom)
            zoomTo(target, focalPoint ?: lastHoverPosition ?: viewportCenter())
        } else {
            resetToFit()
        }
    }

    fun setZoomDirect(targetScale: Float, focalPoint: Offset? = null) {
        val delegate = activeDelegate
        if (delegate != null) {
            delegate.setZoomDirect(targetScale, focalPoint)
            return
        }
        ownIsHoldZoomActive = false
        val clamped = targetScale.coerceIn(minZoom, maxZoom)
        if (abs(clamped - ownFitScale) <= ownFitScale * 0.01f) {
            resetToFit()
        } else {
            zoomTo(clamped, focalPoint ?: viewportCenter())
        }
    }

    fun stepZoom(factor: Float) {
        val delegate = activeDelegate
        if (delegate != null) {
            delegate.stepZoom(factor)
            return
        }
        val target = (ownScale * factor).coerceIn(minZoom, maxZoom)
        setZoomDirect(target, viewportCenter())
    }

    internal fun beginHoldOneToOne(focalPoint: Offset) {
        if (!isFitMode) return
        ownIsHoldZoomActive = true
        val target = 1.0f.coerceIn(minZoom, maxZoom)
        zoomTo(target, focalPoint)
    }

    internal fun endHoldOneToOne() {
        if (ownIsHoldZoomActive) {
            resetToFit()
        }
    }

    internal fun panBy(delta: Offset) {
        ownOffset = clampOffset(ownOffset + delta, ownScale)
    }

    internal fun applyPinch(zoomFactor: Float, panDelta: Offset, centroid: Offset, isStart: Boolean) {
        if (isStart) {
            rawPinchScale = ownScale
        }
        rawPinchScale = (rawPinchScale * zoomFactor).coerceIn(minZoom, maxZoom)

        // Magnetic snap at 100% (±4%) and Fit (±5%)
        val snapped = when {
            abs(rawPinchScale - 1.0f) <= 0.04f && 1.0f in minZoom..maxZoom -> 1.0f
            abs(rawPinchScale - ownFitScale) <= ownFitScale * 0.05f -> ownFitScale
            else -> rawPinchScale
        }

        val oldScale = ownScale
        if (oldScale > 0f) {
            val center = viewportCenter()
            val v = centroid - (center + ownOffset)
            val newOffset = centroid - center - v * (snapped / oldScale) + panDelta
            ownScale = snapped
            ownOffset = clampOffset(newOffset, snapped)
        } else {
            ownScale = snapped
            ownOffset = Offset.Zero
        }
    }

    internal fun zoomByWheel(wheelDeltaY: Float, pointerPos: Offset) {
        val factor = if (wheelDeltaY < 0f) 1.15f else 1f / 1.15f
        val target = (ownScale * factor).coerceIn(minZoom, maxZoom)
        val snapped = when {
            abs(target - 1.0f) <= 0.03f && 1.0f in minZoom..maxZoom -> 1.0f
            target <= ownFitScale * 1.03f -> ownFitScale
            else -> target
        }
        if (abs(snapped - ownFitScale) <= ownFitScale * 0.01f) {
            resetToFit()
        } else {
            zoomTo(snapped, pointerPos)
        }
    }

    private fun zoomTo(newScale: Float, focalPoint: Offset) {
        val oldScale = ownScale.coerceAtLeast(0.001f)
        val center = viewportCenter()
        val v = focalPoint - (center + ownOffset)
        val newOffset = focalPoint - center - v * (newScale / oldScale)
        ownScale = newScale
        rawPinchScale = newScale
        ownOffset = clampOffset(newOffset, newScale)
    }

    private fun viewportCenter(): Offset = Offset(viewportW / 2f, viewportH / 2f)

    private fun clampOffset(candidate: Offset, targetScale: Float): Offset {
        if (viewportW <= 0f || viewportH <= 0f || imageW <= 0f || imageH <= 0f) {
            return Offset.Zero
        }
        val maxDx = max(0f, (imageW * targetScale) / 2f - viewportW / 2f)
        val maxDy = max(0f, (imageH * targetScale) / 2f - viewportH / 2f)
        return Offset(
            x = candidate.x.coerceIn(-maxDx, maxDx),
            y = candidate.y.coerceIn(-maxDy, maxDy),
        )
    }

    private companion object {
        private const val MAX_CACHED_PAGE_CONTROLLERS = 7
    }
}

/**
 * Hardware-accelerated GPU canvas supporting pixel-accurate `1:1` zoom (`scale == 1f` ->
 * 1 image pixel = 1 physical display pixel), `160 ms` press-and-hold 100% loupe with drag,
 * double-tap Fit ↔ 100%, pinch-to-zoom with magnetic snap, trackpad/mouse wheel zoom,
 * and zero-friction gesture handoff to a parent [androidx.compose.foundation.pager.HorizontalPager].
 */
@Composable
fun IrisCanvas(
    assetId: Long,
    bitmap: Bitmap,
    controller: IrisCanvasController,
    onSingleTapInFit: () -> Unit,
    onVerticalSwipeUp: () -> Unit = {},
    onVerticalSwipeDown: () -> Unit = {},
    isPagerScrolling: () -> Boolean = { false },
    onUserInteraction: () -> Unit = {},
    isProgressivePlaceholder: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
    val imageBitmap: ImageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val viewConfig = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()

    val latestSingleTap by rememberUpdatedState(onSingleTapInFit)
    val latestSwipeUp by rememberUpdatedState(onVerticalSwipeUp)
    val latestSwipeDown by rememberUpdatedState(onVerticalSwipeDown)
    val latestIsPagerScrolling by rememberUpdatedState(isPagerScrolling)
    val latestUserInteraction by rememberUpdatedState(onUserInteraction)

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var lastResetKey by remember { mutableStateOf<Pair<Long, Bitmap>?>(null) }
    var lastAssetId by remember { mutableStateOf<Long?>(null) }
    var verticalDragVisualOffset by remember { mutableFloatStateOf(0f) }
    val animatedVerticalOffset by animateFloatAsState(
        targetValue = verticalDragVisualOffset,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "verticalCullDragOffset",
    )

    LaunchedEffect(assetId, bitmap) {
        val key = assetId to bitmap
        if (viewportSize.width > 0 && viewportSize.height > 0 && lastResetKey != key) {
            val isSameAssetSwap = (lastAssetId == assetId)
            lastResetKey = key
            lastAssetId = assetId
            controller.updateGeometry(
                vpW = viewportSize.width.toFloat(),
                vpH = viewportSize.height.toFloat(),
                imgW = bitmap.width.toFloat(),
                imgH = bitmap.height.toFloat(),
                resetToFit = !isSameAssetSwap || controller.isFitMode,
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { newSize ->
                viewportSize = newSize
                val key = assetId to bitmap
                val shouldReset = lastResetKey != key && newSize.width > 0 && newSize.height > 0
                val isSameAssetSwap = (lastAssetId == assetId)
                if (shouldReset) {
                    lastResetKey = key
                    lastAssetId = assetId
                }
                controller.updateGeometry(
                    vpW = newSize.width.toFloat(),
                    vpH = newSize.height.toFloat(),
                    imgW = bitmap.width.toFloat(),
                    imgH = bitmap.height.toFloat(),
                    resetToFit = shouldReset && (!isSameAssetSwap || controller.isFitMode),
                )
            }
            .pointerInput(assetId, bitmap) {
                awaitPointerEventScope {
                    var lastTapTimeMs = 0L
                    var lastTapPos = Offset.Zero
                    var pendingSingleTapJob: Job? = null

                    while (true) {
                        val firstEvent = awaitPointerEvent()
                        when (firstEvent.type) {
                            PointerEventType.Move, PointerEventType.Enter -> {
                                firstEvent.changes.firstOrNull()?.let { ch ->
                                    controller.lastHoverPosition = ch.position
                                }
                                continue
                            }
                            PointerEventType.Exit -> {
                                controller.lastHoverPosition = null
                                continue
                            }
                            PointerEventType.Scroll -> {
                                val change = firstEvent.changes.firstOrNull()
                                if (change != null) {
                                    controller.lastHoverPosition = change.position
                                    controller.zoomByWheel(change.scrollDelta.y, change.position)
                                    latestUserInteraction()
                                    change.consume()
                                }
                                continue
                            }
                            else -> Unit
                        }

                        if (firstEvent.type != PointerEventType.Press) continue
                        val firstChange = firstEvent.changes.firstOrNull { it.pressed } ?: continue
                        val downPos = firstChange.position
                        val downTime = firstChange.uptimeMillis
                        val touchSlop = viewConfig.touchSlop

                        var holdJob: Job? = null
                        var movedBeyondSlop = false
                        var wasMultiTouch = false
                        var pinchStarted = false
                        var handedOffToPager = false
                        var decidedZoomGesture = false
                        var isVerticalCullDrag = false
                        var prevCentroid = downPos
                        var prevSpan = 0f
                        var prevSinglePos = downPos
                        var cumulativeDrag = Offset.Zero
                        val minVerticalSwipePx = 56.dp.toPx()
                        val maxVerticalVisualShiftPx = 32.dp.toPx()

                        val startedInFit = controller.isFitMode
                        val startedAtLeftEdge = controller.isAtLeftEdge()
                        val startedAtRightEdge = controller.isAtRightEdge()
                        val pagerActiveOnPress = latestIsPagerScrolling()

                        if (startedInFit && !pagerActiveOnPress) {
                            holdJob = scope.launch {
                                delay(HOLD_ZOOM_DELAY_MS)
                                if (!latestIsPagerScrolling()) {
                                    controller.beginHoldOneToOne(downPos)
                                }
                            }
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Scroll) {
                                val sc = event.changes.firstOrNull()
                                if (sc != null) {
                                    controller.zoomByWheel(sc.scrollDelta.y, sc.position)
                                    sc.consume()
                                }
                                continue
                            }

                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) {
                                holdJob?.cancel()
                                if (controller.isHoldZoomActive) {
                                    controller.endHoldOneToOne()
                                } else if (isVerticalCullDrag) {
                                    if (abs(cumulativeDrag.y) >= minVerticalSwipePx &&
                                        abs(cumulativeDrag.y) > abs(cumulativeDrag.x) * 1.5f
                                    ) {
                                        if (cumulativeDrag.y < 0f) {
                                            latestSwipeUp()
                                        } else {
                                            latestSwipeDown()
                                        }
                                    }
                                    verticalDragVisualOffset = 0f
                                } else if (!movedBeyondSlop && !wasMultiTouch && !handedOffToPager && !pagerActiveOnPress) {
                                    val sinceLast = downTime - lastTapTimeMs
                                    val dist = (downPos - lastTapPos).getDistance()
                                    if (sinceLast <= DOUBLE_TAP_TIMEOUT_MS && dist <= touchSlop * 3f) {
                                        pendingSingleTapJob?.cancel()
                                        lastTapTimeMs = 0L
                                        controller.toggleFitAndOneToOne(downPos)
                                        latestUserInteraction()
                                    } else {
                                        lastTapTimeMs = downTime
                                        lastTapPos = downPos
                                        pendingSingleTapJob?.cancel()
                                        pendingSingleTapJob = scope.launch {
                                            delay(DOUBLE_TAP_TIMEOUT_MS)
                                            latestSingleTap()
                                        }
                                    }
                                }
                                break
                            }

                            if (pressed.size >= 2) {
                                holdJob?.cancel()
                                verticalDragVisualOffset = 0f
                                isVerticalCullDrag = false
                                if (handedOffToPager || pressed.any { it.isConsumed }) {
                                    handedOffToPager = true
                                    continue
                                }
                                if (controller.isHoldZoomActive) {
                                    controller.endHoldOneToOne()
                                }
                                wasMultiTouch = true

                                val p0 = pressed[0].position
                                val p1 = pressed[1].position
                                val centroid = (p0 + p1) / 2f
                                val span = (p0 - p1).getDistance().coerceAtLeast(1f)

                                if (!pinchStarted) {
                                    pinchStarted = true
                                    prevCentroid = centroid
                                    prevSpan = span
                                    controller.applyPinch(1f, Offset.Zero, centroid, isStart = true)
                                } else {
                                    val zoomFactor = (span / prevSpan).coerceIn(0.5f, 2.0f)
                                    val panDelta = centroid - prevCentroid
                                    controller.applyPinch(zoomFactor, panDelta, centroid, isStart = false)
                                    prevCentroid = centroid
                                    prevSpan = span
                                }
                                latestUserInteraction()
                                pressed.forEach { it.consume() }
                            } else if (wasMultiTouch) {
                                // Keep consuming until all fingers lift so HorizontalPager does not jump
                                pressed.forEach { it.consume() }
                            } else {
                                val current = pressed[0]
                                if (current.isConsumed) {
                                    holdJob?.cancel()
                                    handedOffToPager = true
                                    continue
                                }

                                val delta = current.position - prevSinglePos
                                prevSinglePos = current.position
                                cumulativeDrag += delta

                                if (!movedBeyondSlop && cumulativeDrag.getDistance() > touchSlop) {
                                    movedBeyondSlop = true
                                    holdJob?.cancel()
                                }

                                if (controller.isHoldZoomActive) {
                                    controller.panBy(delta)
                                    latestUserInteraction()
                                    current.consume()
                                } else if (!controller.isFitMode) {
                                    if (!handedOffToPager) {
                                        if (!decidedZoomGesture && movedBeyondSlop) {
                                            decidedZoomGesture = true
                                            val isHorizontal = abs(cumulativeDrag.x) > abs(cumulativeDrag.y) * 1.25f
                                            val wantPrev = startedAtLeftEdge && cumulativeDrag.x > 0f && isHorizontal
                                            val wantNext = startedAtRightEdge && cumulativeDrag.x < 0f && isHorizontal
                                            if (wantPrev || wantNext) {
                                                handedOffToPager = true
                                            }
                                        }
                                        if (!handedOffToPager) {
                                            controller.panBy(delta)
                                            latestUserInteraction()
                                            current.consume()
                                        }
                                    }
                                } else if (!handedOffToPager && !pagerActiveOnPress) {
                                    if (!isVerticalCullDrag &&
                                        movedBeyondSlop &&
                                        abs(cumulativeDrag.y) > abs(cumulativeDrag.x) * 1.5f
                                    ) {
                                        isVerticalCullDrag = true
                                        holdJob?.cancel()
                                    }
                                    if (isVerticalCullDrag) {
                                        verticalDragVisualOffset = (cumulativeDrag.y * 0.22f)
                                            .coerceIn(-maxVerticalVisualShiftPx, maxVerticalVisualShiftPx)
                                        current.consume()
                                    }
                                }
                                // In Fit mode with horizontal 1-finger drag: leave moves unconsumed so
                                // HorizontalPager tracks the finger 1:1 immediately after touchSlop.
                            }
                        }
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (bitmap.isRecycled) return@Canvas
            val imgW = imageBitmap.width.toFloat()
            val imgH = imageBitmap.height.toFloat()
            if (imgW <= 0f || imgH <= 0f) return@Canvas

            val currentScale = controller.scale
            val dstW = (imgW * currentScale).roundToInt().coerceAtLeast(1)
            val dstH = (imgH * currentScale).roundToInt().coerceAtLeast(1)

            val topLeftX = (size.width / 2f + controller.offset.x - dstW / 2f).roundToInt()
            val extraY = if (controller.isFitMode) animatedVerticalOffset else 0f
            val topLeftY = (size.height / 2f + controller.offset.y + extraY - dstH / 2f).roundToInt()

            val quality = when {
                isProgressivePlaceholder -> FilterQuality.Medium
                currentScale > 2.0f -> FilterQuality.None
                currentScale <= 1.0f -> FilterQuality.High
                else -> FilterQuality.Medium
            }
            drawImage(
                image = imageBitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(imageBitmap.width, imageBitmap.height),
                dstOffset = IntOffset(topLeftX, topLeftY),
                dstSize = IntSize(dstW, dstH),
                filterQuality = quality,
            )
        }
    }
}

private const val HOLD_ZOOM_DELAY_MS = 160L
private const val DOUBLE_TAP_TIMEOUT_MS = 260L
