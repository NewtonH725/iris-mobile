package io.github.newtonh725.irismobile.ui.canvas

import android.graphics.Bitmap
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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Stable
class IrisCanvasController {
    var scale by mutableFloatStateOf(1f)
        private set
    var fitScale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    var isHoldZoomActive by mutableStateOf(false)
        private set
    var lastHoverPosition by mutableStateOf<Offset?>(null)
        internal set

    private var rawPinchScale: Float = 1f
    private var viewportW: Float = 0f
    private var viewportH: Float = 0f
    private var imageW: Float = 0f
    private var imageH: Float = 0f

    val minZoom: Float
        get() = fitScale

    val maxZoom: Float
        get() = maxOf(8.0f, fitScale * 1.5f)

    val isFitMode: Boolean
        get() = abs(scale - fitScale) <= fitScale * 0.015f

    internal fun updateGeometry(vpW: Float, vpH: Float, imgW: Float, imgH: Float, resetToFit: Boolean) {
        viewportW = vpW
        viewportH = vpH
        imageW = imgW
        imageH = imgH
        if (vpW > 0f && vpH > 0f && imgW > 0f && imgH > 0f) {
            val newFit = min(vpW / imgW, vpH / imgH).coerceAtLeast(0.01f)
            val wasFit = isFitMode || resetToFit
            fitScale = newFit
            if (wasFit) {
                scale = newFit
                rawPinchScale = newFit
                offset = Offset.Zero
            } else {
                scale = scale.coerceIn(newFit, maxZoom)
                offset = clampOffset(offset, scale)
            }
        }
    }

    fun resetToFit() {
        isHoldZoomActive = false
        scale = fitScale
        rawPinchScale = fitScale
        offset = Offset.Zero
    }

    fun toggleFitAndOneToOne(focalPoint: Offset? = null) {
        isHoldZoomActive = false
        if (isFitMode) {
            val target = 1.0f.coerceIn(minZoom, maxZoom)
            zoomTo(target, focalPoint ?: lastHoverPosition ?: viewportCenter())
        } else {
            resetToFit()
        }
    }

    fun setZoomDirect(targetScale: Float, focalPoint: Offset? = null) {
        isHoldZoomActive = false
        val clamped = targetScale.coerceIn(minZoom, maxZoom)
        if (abs(clamped - fitScale) <= fitScale * 0.01f) {
            resetToFit()
        } else {
            zoomTo(clamped, focalPoint ?: viewportCenter())
        }
    }

    fun stepZoom(factor: Float) {
        val target = (scale * factor).coerceIn(minZoom, maxZoom)
        setZoomDirect(target, viewportCenter())
    }

    internal fun beginHoldOneToOne(focalPoint: Offset) {
        if (!isFitMode) return
        isHoldZoomActive = true
        val target = 1.0f.coerceIn(minZoom, maxZoom)
        zoomTo(target, focalPoint)
    }

    internal fun endHoldOneToOne() {
        if (isHoldZoomActive) {
            resetToFit()
        }
    }

    internal fun panBy(delta: Offset) {
        offset = clampOffset(offset + delta, scale)
    }

    internal fun applyPinch(zoomFactor: Float, panDelta: Offset, centroid: Offset, isStart: Boolean) {
        if (isStart) {
            rawPinchScale = scale
        }
        rawPinchScale = (rawPinchScale * zoomFactor).coerceIn(minZoom, maxZoom)

        // Magnetic snap at 100% (±4%) and Fit (±5%)
        val snapped = when {
            abs(rawPinchScale - 1.0f) <= 0.04f && 1.0f in minZoom..maxZoom -> 1.0f
            abs(rawPinchScale - fitScale) <= fitScale * 0.05f -> fitScale
            else -> rawPinchScale
        }

        val oldScale = scale
        if (oldScale > 0f) {
            val center = viewportCenter()
            val v = centroid - (center + offset)
            val newOffset = centroid - center - v * (snapped / oldScale) + panDelta
            scale = snapped
            offset = clampOffset(newOffset, snapped)
        } else {
            scale = snapped
            offset = Offset.Zero
        }
    }

    internal fun zoomByWheel(wheelDeltaY: Float, pointerPos: Offset) {
        val factor = if (wheelDeltaY < 0f) 1.15f else 1f / 1.15f
        val target = (scale * factor).coerceIn(minZoom, maxZoom)
        val snapped = when {
            abs(target - 1.0f) <= 0.03f && 1.0f in minZoom..maxZoom -> 1.0f
            target <= fitScale * 1.03f -> fitScale
            else -> target
        }
        if (abs(snapped - fitScale) <= fitScale * 0.01f) {
            resetToFit()
        } else {
            zoomTo(snapped, pointerPos)
        }
    }

    private fun zoomTo(newScale: Float, focalPoint: Offset) {
        val oldScale = scale.coerceAtLeast(0.001f)
        val center = viewportCenter()
        val v = focalPoint - (center + offset)
        val newOffset = focalPoint - center - v * (newScale / oldScale)
        scale = newScale
        rawPinchScale = newScale
        offset = clampOffset(newOffset, newScale)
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
}

/**
 * Hardware-accelerated GPU canvas supporting pixel-accurate `1:1` zoom (`scale == 1f` ->
 * 1 image pixel = 1 physical display pixel), `160 ms` press-and-hold 100% loupe with drag,
 * double-tap Fit ↔ 100%, pinch-to-zoom with magnetic snap, horizontal swipe in Fit,
 * and trackpad/mouse wheel zoom.
 */
@Composable
fun IrisCanvas(
    assetId: Long,
    bitmap: Bitmap,
    controller: IrisCanvasController,
    onNextPhoto: () -> Unit,
    onPreviousPhoto: () -> Unit,
    onSingleTapInFit: () -> Unit,
    onUserInteraction: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
    val imageBitmap: ImageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val viewConfig = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()

    val latestNext by rememberUpdatedState(onNextPhoto)
    val latestPrev by rememberUpdatedState(onPreviousPhoto)
    val latestSingleTap by rememberUpdatedState(onSingleTapInFit)
    val latestUserInteraction by rememberUpdatedState(onUserInteraction)

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var lastResetKey by remember { mutableStateOf<Pair<Long, Bitmap>?>(null) }
    var swipeVisualOffsetX by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(assetId, bitmap) {
        val key = assetId to bitmap
        if (viewportSize.width > 0 && viewportSize.height > 0 && lastResetKey != key) {
            lastResetKey = key
            controller.updateGeometry(
                vpW = viewportSize.width.toFloat(),
                vpH = viewportSize.height.toFloat(),
                imgW = bitmap.width.toFloat(),
                imgH = bitmap.height.toFloat(),
                resetToFit = true,
            )
            swipeVisualOffsetX = 0f
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { newSize ->
                viewportSize = newSize
                val key = assetId to bitmap
                val shouldReset = lastResetKey != key && newSize.width > 0 && newSize.height > 0
                if (shouldReset) {
                    lastResetKey = key
                    swipeVisualOffsetX = 0f
                }
                controller.updateGeometry(
                    vpW = newSize.width.toFloat(),
                    vpH = newSize.height.toFloat(),
                    imgW = bitmap.width.toFloat(),
                    imgH = bitmap.height.toFloat(),
                    resetToFit = shouldReset,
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
                        var prevCentroid = downPos
                        var prevSpan = 0f
                        var prevSinglePos = downPos
                        var cumulativeDrag = Offset.Zero
                        var isHorizontalSwipe = false

                        val startedInFit = controller.isFitMode
                        if (startedInFit) {
                            holdJob = scope.launch {
                                delay(HOLD_ZOOM_DELAY_MS)
                                controller.beginHoldOneToOne(downPos)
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
                                } else if (isHorizontalSwipe) {
                                    val threshold = max(140f, size.width * 0.14f)
                                    if (cumulativeDrag.x <= -threshold) {
                                        latestNext()
                                    } else if (cumulativeDrag.x >= threshold) {
                                        latestPrev()
                                    }
                                    swipeVisualOffsetX = 0f
                                } else if (!movedBeyondSlop && !wasMultiTouch) {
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
                                if (controller.isHoldZoomActive) {
                                    controller.endHoldOneToOne()
                                }
                                swipeVisualOffsetX = 0f
                                isHorizontalSwipe = false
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
                            } else if (!wasMultiTouch) {
                                val current = pressed[0]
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
                                    controller.panBy(delta)
                                    latestUserInteraction()
                                    current.consume()
                                } else if (movedBeyondSlop) {
                                    if (!isHorizontalSwipe && abs(cumulativeDrag.x) > abs(cumulativeDrag.y) * 1.1f) {
                                        isHorizontalSwipe = true
                                    }
                                    if (isHorizontalSwipe) {
                                        swipeVisualOffsetX = cumulativeDrag.x * 0.35f
                                        current.consume()
                                    }
                                }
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
            val extraX = if (controller.isFitMode) swipeVisualOffsetX else 0f

            val topLeftX = (size.width / 2f + controller.offset.x + extraX - dstW / 2f).roundToInt()
            val topLeftY = (size.height / 2f + controller.offset.y - dstH / 2f).roundToInt()

            val quality = when {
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
