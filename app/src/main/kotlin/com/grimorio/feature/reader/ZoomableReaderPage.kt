package com.grimorio.feature.reader

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil3.compose.AsyncImage
import com.grimorio.app.ui.theme.LocalReduceMotion
import com.grimorio.core.model.ReaderScaleType
import com.grimorio.core.preferences.TapZonePreset
import com.grimorio.engine.api.NormalizedRect
import com.grimorio.engine.api.PageDimensions
import com.grimorio.engine.api.ReaderEngine
import com.grimorio.engine.api.coil.ReaderPageRequest
import com.grimorio.engine.image.PageColorCache
import com.grimorio.engine.image.PanelCache
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private data class HighResZoomTile(
    val bitmap: Bitmap,
    val cropRect: NormalizedRect,
)

/**
 * Single paged-mode reader canvas featuring:
 * - Base page decoded via Coil 3 custom [ReaderPageRequest] (`ReaderPageCoilFetcher`).
 * - Smooth pinch-to-zoom (`1f..5f`) & free pan (`offsetX`, `offsetY`) dynamically clamped to
 *   the actual rendered page bounds so the page never escapes off-screen.
 * - Anti-conflict pager lock: reports [onZoomStateChanged] (`scale > 1.05f`) so `HorizontalPager`
 *   disables `userScrollEnabled` while zoomed, preventing accidental page turns during pan.
 * - Double-tap spring toggle (`1f <-> 2.5f`) centered accurately on the tapped coordinate.
 * - Automatic reset (`scale = 1f`, `offset = Offset.Zero`) on page change.
 * - High-resolution sub-region tiling (`BitmapRegionDecoder` / `PdfRenderer` Matrix) overlaid
 *   dynamically when zoomed (`scale >= 1.45x`).
 */
@Composable
fun ZoomableReaderPage(
    documentKey: String,
    pageIndex: Int,
    engine: ReaderEngine,
    scaleType: ReaderScaleType,
    isCurrentPage: Boolean,
    onLeftZoneTap: () -> Unit,
    onCenterZoneTap: () -> Unit,
    onRightZoneTap: () -> Unit,
    modifier: Modifier = Modifier,
    onZoomStateChanged: (Boolean) -> Unit = {},
    isRtl: Boolean = false,
    autoCrop: Boolean = false,
    smartDark: Boolean = false,
    paperTint: Color? = null,
    smartPanel: Boolean = false,
    tapZonePreset: TapZonePreset = TapZonePreset.STANDARD,
    autoFitDoubleSpreads: Boolean = true,
) {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val currentOnZoomStateChanged by rememberUpdatedState(onZoomStateChanged)

    var scale by remember(documentKey, pageIndex) { mutableFloatStateOf(1f) }
    var offsetX by remember(documentKey, pageIndex) { mutableFloatStateOf(0f) }
    var offsetY by remember(documentKey, pageIndex) { mutableFloatStateOf(0f) }
    var pageDims by remember(documentKey, pageIndex) { mutableStateOf<PageDimensions?>(null) }
    var highResTile by remember(documentKey, pageIndex) { mutableStateOf<HighResZoomTile?>(null) }

    // Smart Dark: null = still analysing (page hidden to avoid a white flash), true = invert
    var invertPage by remember(documentKey, pageIndex) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(smartDark, documentKey, pageIndex) {
        invertPage = if (smartDark) PageColorCache.isMonochrome(engine, documentKey, pageIndex) else false
    }

    // Smart Panel View
    var panels by remember(documentKey, pageIndex) { mutableStateOf<List<NormalizedRect>>(emptyList()) }
    var panelIndex by remember(documentKey, pageIndex) { mutableIntStateOf(-1) }
    LaunchedEffect(smartPanel, isRtl, documentKey, pageIndex) {
        panelIndex = -1
        panels = if (smartPanel) PanelCache.panelsFor(engine, documentKey, pageIndex, isRtl) else emptyList()
    }
    val reduceMotion = LocalReduceMotion.current

    // Report zoom state (> 1.05f) for the active page so HorizontalPager disables swipe while zoomed
    val isZoomed = scale > PAGER_LOCK_SCALE_THRESHOLD
    LaunchedEffect(isCurrentPage, isZoomed) {
        if (isCurrentPage) {
            currentOnZoomStateChanged(isZoomed)
        }
    }

    // Reset zoom & pan automatically when swiping away from this page
    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage) {
            panelIndex = -1
            if (scale != 1f || offsetX != 0f || offsetY != 0f) {
                scale = 1f
                offsetX = 0f
                offsetY = 0f
            }
        }
    }

    LaunchedEffect(documentKey, pageIndex) {
        runCatching { engine.getPageDimensions(pageIndex) }
            .onSuccess { pageDims = it }
    }

    DisposableEffect(documentKey, pageIndex) {
        onDispose {
            highResTile = null
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        val viewportW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val viewportH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        val dims = pageDims
        val effectiveScaleType = if (autoFitDoubleSpreads && dims?.isDoublePageSpread == true) {
            ReaderScaleType.FIT_PAGE
        } else {
            scaleType
        }
        val contentSize = remember(dims, viewportW, viewportH, effectiveScaleType) {
            computeDisplayedContentSize(
                dims = dims,
                viewportW = viewportW,
                viewportH = viewportH,
                scaleType = effectiveScaleType,
            )
        }

        // Re-clamp offsets dynamically if viewport or scaleType changes (e.g. fullscreen toggle or rotation)
        LaunchedEffect(contentSize, viewportW, viewportH) {
            val maxPanX = max(0f, (contentSize.first * scale - viewportW) / 2f)
            val maxPanY = max(0f, (contentSize.second * scale - viewportH) / 2f)
            offsetX = offsetX.coerceIn(-maxPanX, maxPanX)
            offsetY = offsetY.coerceIn(-maxPanY, maxPanY)
        }

        // High-resolution subsampled region tile loader when zoomed in
        LaunchedEffect(isCurrentPage, scale, offsetX, offsetY, contentSize) {
            if (!isCurrentPage || scale < HIGH_RES_TILE_THRESHOLD || contentSize.first <= 0f || contentSize.second <= 0f) {
                highResTile = null
                return@LaunchedEffect
            }

            delay(TILE_DEBOUNCE_MS)

            val contentW = contentSize.first
            val contentH = contentSize.second
            val scaledContentW = contentW * scale
            val scaledContentH = contentH * scale

            val contentLeftOnScreen = (viewportW - scaledContentW) / 2f + offsetX
            val contentTopOnScreen = (viewportH - scaledContentH) / 2f + offsetY

            val normLeft = ((0f - contentLeftOnScreen) / scaledContentW).coerceIn(0f, 1f)
            val normTop = ((0f - contentTopOnScreen) / scaledContentH).coerceIn(0f, 1f)
            val normRight = ((viewportW - contentLeftOnScreen) / scaledContentW).coerceIn(normLeft, 1f)
            val normBottom = ((viewportH - contentTopOnScreen) / scaledContentH).coerceIn(normTop, 1f)

            val crop = NormalizedRect(normLeft, normTop, normRight, normBottom)
            if (crop.widthFraction <= 0.01f || crop.heightFraction <= 0.01f) return@LaunchedEffect

            val rendered = runCatching {
                engine.renderPageRegion(
                    pageIndex = pageIndex,
                    cropRect = crop,
                    targetWidthPx = viewportW.roundToInt(),
                    targetHeightPx = viewportH.roundToInt(),
                )
            }.getOrNull() ?: return@LaunchedEffect

            highResTile = HighResZoomTile(bitmap = rendered, cropRect = crop)
        }

        val contentScale = when (effectiveScaleType) {
            ReaderScaleType.FIT_PAGE -> ContentScale.Fit
            ReaderScaleType.FIT_WIDTH -> ContentScale.FillWidth
            ReaderScaleType.FIT_HEIGHT -> ContentScale.FillHeight
            ReaderScaleType.ORIGINAL -> ContentScale.Inside
        }

        val pageRequest = remember(documentKey, pageIndex, engine, autoCrop) {
            ReaderPageRequest(
                documentKey = documentKey,
                pageIndex = pageIndex,
                engine = engine,
                autoCrop = autoCrop,
            )
        }

        fun animateZoomAndPan(targetScale: Float, targetX: Float, targetY: Float) {
            val startS = scale
            val startX = offsetX
            val startY = offsetY
            coroutineScope.launch {
                if (reduceMotion) {
                    scale = targetScale
                    offsetX = targetX
                    offsetY = targetY
                } else {
                    Animatable(0f).animateTo(
                        targetValue = 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ) {
                        scale = startS + (targetScale - startS) * value
                        offsetX = startX + (targetX - startX) * value
                        offsetY = startY + (targetY - startY) * value
                    }
                }
            }
        }

        fun focusPanel(index: Int) {
            panelIndex = index
            var ts = 1f
            var tx = 0f
            var ty = 0f
            if (index >= 0) {
                val r = panels[index]
                val cw = contentSize.first
                val ch = contentSize.second
                ts = (min(viewportW / (r.widthFraction * cw), viewportH / (r.heightFraction * ch)) * 0.96f)
                    .coerceIn(1f, MAX_ZOOM_SCALE)
                val maxPanX = max(0f, (cw * ts - viewportW) / 2f)
                val maxPanY = max(0f, (ch * ts - viewportH) / 2f)
                tx = (-((r.left + r.right) / 2f - 0.5f) * cw * ts).coerceIn(-maxPanX, maxPanX)
                ty = (-((r.top + r.bottom) / 2f - 0.5f) * ch * ts).coerceIn(-maxPanY, maxPanY)
            }
            animateZoomAndPan(ts, tx, ty)
        }

        val panelNav by rememberUpdatedState<(Boolean) -> Boolean> { forward ->
            when {
                !smartPanel || panels.size < 2 -> false
                forward && panelIndex < panels.lastIndex -> { focusPanel(panelIndex + 1); true }
                !forward && panelIndex >= 0 -> { focusPanel(panelIndex - 1); true }
                else -> false
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (smartDark && invertPage == null) 0f else 1f }
                .pageColorEffects(invert = invertPage == true, tint = paperTint)
                .pointerInput(documentKey, pageIndex, contentSize, viewportW, viewportH) {
                    detectTapGestures(
                        onDoubleTap = { tapOffset ->
                            panelIndex = -1
                            val targetScale = if (scale > PAGER_LOCK_SCALE_THRESHOLD) 1f else DOUBLE_TAP_ZOOM
                            val maxPanX = max(0f, (contentSize.first * targetScale - viewportW) / 2f)
                            val maxPanY = max(0f, (contentSize.second * targetScale - viewportH) / 2f)

                            // Center zoom accurately around the tapped point in page space
                            val targetOffX = if (targetScale == 1f) {
                                0f
                            } else {
                                val pointFromCenterX = tapOffset.x - viewportW / 2f - offsetX
                                val ratio = targetScale / scale.coerceAtLeast(1f)
                                (offsetX - pointFromCenterX * (ratio - 1f)).coerceIn(-maxPanX, maxPanX)
                            }
                            val targetOffY = if (targetScale == 1f) {
                                0f
                            } else {
                                val pointFromCenterY = tapOffset.y - viewportH / 2f - offsetY
                                val ratio = targetScale / scale.coerceAtLeast(1f)
                                (offsetY - pointFromCenterY * (ratio - 1f)).coerceIn(-maxPanY, maxPanY)
                            }

                            animateZoomAndPan(targetScale, targetOffX, targetOffY)
                        },
                        onTap = { tap ->
                            // While zoomed in (> 1.05f), edge taps do NOT accidentally flip pages;
                            // center tap still toggles HUD / floating fullscreen exit pill.
                            if (scale > PAGER_LOCK_SCALE_THRESHOLD) {
                                onCenterZoneTap()
                                return@detectTapGestures
                            }

                            when (tapZonePreset) {
                                TapZonePreset.CENTER_ONLY -> onCenterZoneTap()
                                TapZonePreset.WIDE_EDGES -> when {
                                    tap.x < size.width * 0.35f -> { if (!panelNav(isRtl)) onLeftZoneTap() }
                                    tap.x > size.width * 0.65f -> { if (!panelNav(!isRtl)) onRightZoneTap() }
                                    else -> onCenterZoneTap()
                                }
                                TapZonePreset.KINDLE_L -> {
                                    val isBackZone = if (isRtl) tap.x > size.width * 0.82f else tap.x < size.width * 0.18f
                                    val isForwardZone = tap.y > size.height * 0.76f ||
                                        (if (isRtl) tap.x < size.width * 0.36f else tap.x > size.width * 0.64f)
                                    when {
                                        isBackZone -> if (!panelNav(false)) { if (isRtl) onRightZoneTap() else onLeftZoneTap() }
                                        isForwardZone -> if (!panelNav(true)) { if (isRtl) onLeftZoneTap() else onRightZoneTap() }
                                        else -> onCenterZoneTap()
                                    }
                                }
                                TapZonePreset.STANDARD -> when {
                                    tap.x < size.width * TAP_ZONE_EDGE_FRACTION -> { if (!panelNav(isRtl)) onLeftZoneTap() }
                                    tap.x > size.width * (1f - TAP_ZONE_EDGE_FRACTION) -> { if (!panelNav(!isRtl)) onRightZoneTap() }
                                    else -> onCenterZoneTap()
                                }
                            }
                        },
                    )
                }
                .pointerInput(documentKey, pageIndex, contentSize, viewportW, viewportH) {
                    // Free pinch-to-zoom & pan with dynamic bounds clamping.
                    // When scale <= 1.05f and 1 finger drags horizontally, HorizontalPager owns page swiping;
                    // when scale > 1.05f, HorizontalPager has userScrollEnabled = false so 1-finger pan is 100% free!
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.count { it.pressed }
                            val canVerticalScrollAt1x = contentSize.second > viewportH + 2f

                            if (activePointers >= 2 || scale > PAGER_LOCK_SCALE_THRESHOLD || canVerticalScrollAt1x) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = false)

                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                    val prevScale = scale
                                    val newScale = (prevScale * zoomChange).coerceIn(1f, MAX_ZOOM_SCALE)
                                    val scaleRatio = newScale / prevScale.coerceAtLeast(1f)

                                    // Anchor pinch zoom around finger centroid + apply free pan
                                    val centroidDx = if (centroid != Offset.Unspecified && activePointers >= 2) {
                                        (centroid.x - viewportW / 2f - offsetX) * (scaleRatio - 1f)
                                    } else {
                                        0f
                                    }
                                    val centroidDy = if (centroid != Offset.Unspecified && activePointers >= 2) {
                                        (centroid.y - viewportH / 2f - offsetY) * (scaleRatio - 1f)
                                    } else {
                                        0f
                                    }

                                    val maxPanX = max(0f, (contentSize.first * newScale - viewportW) / 2f)
                                    val maxPanY = max(0f, (contentSize.second * newScale - viewportH) / 2f)

                                    val rawX = if (newScale <= 1.01f && maxPanX <= 0f) 0f else offsetX + panChange.x - centroidDx
                                    val rawY = if (newScale <= 1.01f && maxPanY <= 0f) 0f else offsetY + panChange.y - centroidDy

                                    val clampedX = rawX.coerceIn(-maxPanX, maxPanX)
                                    val clampedY = rawY.coerceIn(-maxPanY, maxPanY)

                                    val isPureHorizontalAt1x = activePointers == 1 &&
                                        newScale <= PAGER_LOCK_SCALE_THRESHOLD &&
                                        abs(panChange.x) > abs(panChange.y)

                                    scale = newScale
                                    offsetX = clampedX
                                    offsetY = clampedY

                                    if (!isPureHorizontalAt1x && centroid != Offset.Unspecified) {
                                        event.changes.forEach { change ->
                                            if (change.positionChanged()) {
                                                change.consume()
                                            }
                                        }
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        // Snap cleanly back to 1f if user pinched down very close to 1.0
                        if (scale in 1.0001f..PAGER_LOCK_SCALE_THRESHOLD) {
                            scale = 1f
                            if (contentSize.first <= viewportW) offsetX = 0f
                            if (contentSize.second <= viewportH) offsetY = 0f
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = pageRequest,
                contentDescription = "Pagina ${pageIndex + 1}",
                contentScale = contentScale,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offsetX
                        translationY = offsetY
                    },
            )

            // Crisp high-resolution zoomed sub-region tile overlay
            val activeTile = highResTile
            if (activeTile != null && !activeTile.bitmap.isRecycled && scale >= HIGH_RES_TILE_THRESHOLD) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val contentW = contentSize.first
                    val contentH = contentSize.second
                    val scaledW = contentW * scale
                    val scaledH = contentH * scale

                    val contentLeft = (viewportW - scaledW) / 2f + offsetX
                    val contentTop = (viewportH - scaledH) / 2f + offsetY

                    val dstLeft = (contentLeft + activeTile.cropRect.left * scaledW).roundToInt()
                    val dstTop = (contentTop + activeTile.cropRect.top * scaledH).roundToInt()
                    val dstW = (activeTile.cropRect.widthFraction * scaledW).roundToInt().coerceAtLeast(1)
                    val dstH = (activeTile.cropRect.heightFraction * scaledH).roundToInt().coerceAtLeast(1)

                    drawImage(
                        image = activeTile.bitmap.asImageBitmap(),
                        dstOffset = IntOffset(dstLeft, dstTop),
                        dstSize = IntSize(dstW, dstH),
                    )
                }
            }
        }
    }
}

private fun computeDisplayedContentSize(
    dims: PageDimensions?,
    viewportW: Float,
    viewportH: Float,
    scaleType: ReaderScaleType,
): Pair<Float, Float> {
    if (dims == null || dims.width <= 0 || dims.height <= 0) {
        return viewportW to viewportH
    }
    val aspect = dims.aspectRatio
    return when (scaleType) {
        ReaderScaleType.FIT_WIDTH -> {
            val w = viewportW
            val h = (w / aspect).coerceAtLeast(1f)
            w to h
        }
        ReaderScaleType.FIT_HEIGHT -> {
            val h = viewportH
            val w = (h * aspect).coerceAtLeast(1f)
            w to h
        }
        ReaderScaleType.FIT_PAGE, ReaderScaleType.ORIGINAL -> {
            val fitScale = min(viewportW / dims.width.toFloat(), viewportH / dims.height.toFloat())
            (dims.width * fitScale) to (dims.height * fitScale)
        }
    }
}

private const val TAP_ZONE_EDGE_FRACTION = 0.24f
private const val PAGER_LOCK_SCALE_THRESHOLD = 1.05f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val MAX_ZOOM_SCALE = 5.0f
private const val HIGH_RES_TILE_THRESHOLD = 1.45f
private const val TILE_DEBOUNCE_MS = 110L
