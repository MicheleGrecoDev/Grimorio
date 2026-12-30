package com.grimorio.feature.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import coil3.compose.AsyncImage
import com.grimorio.app.ui.theme.LocalReduceMotion
import com.grimorio.core.preferences.TapZonePreset
import com.grimorio.engine.api.ReaderEngine
import com.grimorio.engine.api.coil.ReaderPageRequest
import com.grimorio.engine.image.PageColorCache
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

/**
 * Represents a logical spread slot in Landscape / Expanded Tablet double-page mode.
 * [pages] contains either 1 page index (e.g. Page 1 when "Sfalsa copertina" is active,
 * a native wide spread, or an odd final page) or 2 sequential page indices (`[first, second]`).
 */
@Immutable
data class ReaderPageSpread(
    val pages: List<Int>,
) {
    init {
        require(pages.size in 1..2) { "Uno spread deve contenere 1 o 2 pagine" }
    }

    val primaryPage: Int
        get() = pages.first()

    val maxPage: Int
        get() = pages.last()

    operator fun contains(pageIndex: Int): Boolean = pageIndex in pages
}

object DoublePageSpreadLayout {

    /**
     * Groups `[0 until totalPages]` into 1- or 2-page spreads:
     * - When [offsetCoverPage] is `true` ("Sfalsa copertina" ON, default):
     *   Page 0 (Pagina 1) stays alone -> `[0]`, `[1, 2]`, `[3, 4]`, ...
     * - When [offsetCoverPage] is `false`:
     *   Pairs from Page 0 -> `[0, 1]`, `[2, 3]`, `[4, 5]`, ...
     * - Any page in [widePageIndices] (already a panoramic double-page scan) occupies its own single slot.
     */
    fun buildSpreads(
        totalPages: Int,
        offsetCoverPage: Boolean,
        widePageIndices: Set<Int> = emptySet(),
    ): List<ReaderPageSpread> {
        if (totalPages <= 0) return emptyList()
        val result = ArrayList<ReaderPageSpread>((totalPages + 1) / 2 + 1)
        var idx = 0

        if (offsetCoverPage) {
            result.add(ReaderPageSpread(listOf(0)))
            idx = 1
        }

        while (idx < totalPages) {
            if (idx in widePageIndices) {
                result.add(ReaderPageSpread(listOf(idx)))
                idx += 1
                continue
            }
            val next = idx + 1
            if (next < totalPages && next !in widePageIndices) {
                result.add(ReaderPageSpread(listOf(idx, next)))
                idx += 2
            } else {
                result.add(ReaderPageSpread(listOf(idx)))
                idx += 1
            }
        }
        return result
    }

    /**
     * Finds the spread index containing [pageIndex], falling back to the nearest valid spread.
     */
    fun spreadIndexForPage(spreads: List<ReaderPageSpread>, pageIndex: Int): Int {
        if (spreads.isEmpty()) return 0
        val exact = spreads.indexOfFirst { pageIndex in it }
        if (exact >= 0) return exact
        return if (pageIndex <= 0) 0 else spreads.lastIndex
    }
}

/**
 * Side-by-side 2-page spread canvas for Landscape / Tablet (`WindowWidthSizeClass.Expanded`)
 * Manga & Comics reading:
 * - Respects reading direction:
 *   - **RTL (Manga)**: `[secondPage | firstPage]` (read Right -> Left, joined at center spine).
 *   - **LTR (Comics)**: `[firstPage | secondPage]` (read Left -> Right, joined at center spine).
 * - Supports smooth pinch-to-zoom (`1f..5f`), double-tap (`1f <-> 2.5f`), clamped pan,
 *   and anti-conflict `HorizontalPager` lock (`scale > 1.05f`).
 */
@Composable
fun ZoomableDoubleSpreadPage(
    documentKey: String,
    spread: ReaderPageSpread,
    engine: ReaderEngine,
    isCurrentSpread: Boolean,
    isRtl: Boolean,
    autoCrop: Boolean,
    smartDark: Boolean,
    paperTint: Color?,
    tapZonePreset: TapZonePreset,
    onLeftZoneTap: () -> Unit,
    onCenterZoneTap: () -> Unit,
    onRightZoneTap: () -> Unit,
    modifier: Modifier = Modifier,
    onZoomStateChanged: (Boolean) -> Unit = {},
) {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val reduceMotion = LocalReduceMotion.current
    val currentOnZoomStateChanged by rememberUpdatedState(onZoomStateChanged)

    val spreadKey = "${spread.primaryPage}_${spread.maxPage}"
    var scale by remember(documentKey, spreadKey) { mutableFloatStateOf(1f) }
    var offsetX by remember(documentKey, spreadKey) { mutableFloatStateOf(0f) }
    var offsetY by remember(documentKey, spreadKey) { mutableFloatStateOf(0f) }

    val isZoomed = scale > SPREAD_LOCK_SCALE_THRESHOLD
    LaunchedEffect(isCurrentSpread, isZoomed) {
        if (isCurrentSpread) {
            currentOnZoomStateChanged(isZoomed)
        }
    }

    LaunchedEffect(isCurrentSpread) {
        if (!isCurrentSpread && (scale != 1f || offsetX != 0f || offsetY != 0f)) {
            scale = 1f
            offsetX = 0f
            offsetY = 0f
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        val viewportW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val viewportH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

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

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(documentKey, spreadKey, viewportW, viewportH) {
                    detectTapGestures(
                        onDoubleTap = { tapOffset ->
                            val targetScale = if (scale > SPREAD_LOCK_SCALE_THRESHOLD) 1f else SPREAD_DOUBLE_TAP_ZOOM
                            val maxPanX = max(0f, (viewportW * (targetScale - 1f)) / 2f)
                            val maxPanY = max(0f, (viewportH * (targetScale - 1f)) / 2f)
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
                            if (scale > SPREAD_LOCK_SCALE_THRESHOLD) {
                                onCenterZoneTap()
                                return@detectTapGestures
                            }
                            when (tapZonePreset) {
                                TapZonePreset.CENTER_ONLY -> onCenterZoneTap()
                                TapZonePreset.WIDE_EDGES -> when {
                                    tap.x < size.width * 0.35f -> onLeftZoneTap()
                                    tap.x > size.width * 0.65f -> onRightZoneTap()
                                    else -> onCenterZoneTap()
                                }
                                TapZonePreset.KINDLE_L -> {
                                    val isBackZone = if (isRtl) tap.x > size.width * 0.82f else tap.x < size.width * 0.18f
                                    val isForwardZone = tap.y > size.height * 0.76f ||
                                        (if (isRtl) tap.x < size.width * 0.36f else tap.x > size.width * 0.64f)
                                    when {
                                        isBackZone -> if (isRtl) onRightZoneTap() else onLeftZoneTap()
                                        isForwardZone -> if (isRtl) onLeftZoneTap() else onRightZoneTap()
                                        else -> onCenterZoneTap()
                                    }
                                }
                                TapZonePreset.STANDARD -> when {
                                    tap.x < size.width * 0.24f -> onLeftZoneTap()
                                    tap.x > size.width * 0.76f -> onRightZoneTap()
                                    else -> onCenterZoneTap()
                                }
                            }
                        },
                    )
                }
                .pointerInput(documentKey, spreadKey, viewportW, viewportH) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.count { it.pressed }
                            if (activePointers >= 2 || scale > SPREAD_LOCK_SCALE_THRESHOLD) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = false)
                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                    val prevScale = scale
                                    val newScale = (prevScale * zoomChange).coerceIn(1f, SPREAD_MAX_ZOOM)
                                    val scaleRatio = newScale / prevScale.coerceAtLeast(1f)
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
                                    val maxPanX = max(0f, (viewportW * (newScale - 1f)) / 2f)
                                    val maxPanY = max(0f, (viewportH * (newScale - 1f)) / 2f)

                                    val clampedX = if (newScale <= 1.01f) 0f else (offsetX + panChange.x - centroidDx).coerceIn(-maxPanX, maxPanX)
                                    val clampedY = if (newScale <= 1.01f) 0f else (offsetY + panChange.y - centroidDy).coerceIn(-maxPanY, maxPanY)

                                    val isPureHorizontalAt1x = activePointers == 1 &&
                                        newScale <= SPREAD_LOCK_SCALE_THRESHOLD &&
                                        abs(panChange.x) > abs(panChange.y)

                                    scale = newScale
                                    offsetX = clampedX
                                    offsetY = clampedY

                                    if (!isPureHorizontalAt1x && centroid != Offset.Unspecified) {
                                        event.changes.forEach { change ->
                                            if (change.positionChanged()) change.consume()
                                        }
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        if (scale in 1.0001f..SPREAD_LOCK_SCALE_THRESHOLD) {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        }
                    }
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offsetX
                    translationY = offsetY
                },
            contentAlignment = Alignment.Center,
        ) {
            if (spread.pages.size == 1) {
                SpreadLeafPage(
                    documentKey = documentKey,
                    pageIndex = spread.pages[0],
                    engine = engine,
                    autoCrop = autoCrop,
                    smartDark = smartDark,
                    paperTint = paperTint,
                    alignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                val leftPageIndex = if (isRtl) spread.pages[1] else spread.pages[0]
                val rightPageIndex = if (isRtl) spread.pages[0] else spread.pages[1]
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SpreadLeafPage(
                        documentKey = documentKey,
                        pageIndex = leftPageIndex,
                        engine = engine,
                        autoCrop = autoCrop,
                        smartDark = smartDark,
                        paperTint = paperTint,
                        alignment = Alignment.CenterEnd,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    SpreadLeafPage(
                        documentKey = documentKey,
                        pageIndex = rightPageIndex,
                        engine = engine,
                        autoCrop = autoCrop,
                        smartDark = smartDark,
                        paperTint = paperTint,
                        alignment = Alignment.CenterStart,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SpreadLeafPage(
    documentKey: String,
    pageIndex: Int,
    engine: ReaderEngine,
    autoCrop: Boolean,
    smartDark: Boolean,
    paperTint: Color?,
    alignment: Alignment,
    modifier: Modifier = Modifier,
) {
    var invertPage by remember(documentKey, pageIndex) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(smartDark, documentKey, pageIndex) {
        invertPage = if (smartDark) PageColorCache.isMonochrome(engine, documentKey, pageIndex) else false
    }

    val request = remember(documentKey, pageIndex, engine, autoCrop) {
        ReaderPageRequest(
            documentKey = documentKey,
            pageIndex = pageIndex,
            engine = engine,
            autoCrop = autoCrop,
        )
    }

    Box(
        modifier = modifier
            .graphicsLayer { alpha = if (smartDark && invertPage == null) 0f else 1f }
            .pageColorEffects(invert = invertPage == true, tint = paperTint),
        contentAlignment = alignment,
    ) {
        AsyncImage(
            model = request,
            contentDescription = "Pagina ${pageIndex + 1}",
            contentScale = ContentScale.Fit,
            alignment = alignment,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private const val SPREAD_LOCK_SCALE_THRESHOLD = 1.05f
private const val SPREAD_DOUBLE_TAP_ZOOM = 2.5f
private const val SPREAD_MAX_ZOOM = 5.0f
