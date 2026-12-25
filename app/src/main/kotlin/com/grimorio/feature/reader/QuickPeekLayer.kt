package com.grimorio.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.grimorio.core.database.entity.PinnedReferenceEntity
import com.grimorio.core.model.ReaderScaleType
import com.grimorio.engine.api.ReaderEngine

/**
 * Quick Peek: discreet edge chips for pinned reference pages (maps, character sheets).
 *
 * - **Press & hold** a chip: the pinned page shows over the current one (zoomable); release → back instantly.
 * - **Quick tap**: the overlay stays open; tap outside the page to dismiss.
 */
@Composable
fun QuickPeekLayer(
    pins: List<PinnedReferenceEntity>,
    currentPage: Int,
    documentKey: String,
    engine: ReaderEngine,
    isRtl: Boolean,
    smartDark: Boolean,
    paperTint: Color?,
    modifier: Modifier = Modifier,
) {
    val visiblePins = pins.filter { it.pageIndex != currentPage }
    var peeked by remember { mutableStateOf<PinnedReferenceEntity?>(null) }
    val haptic = LocalHapticFeedback.current

    // The page being peeked at may become the current one (user navigates to it): close the overlay.
    if (peeked != null && peeked!!.pageIndex == currentPage) peeked = null

    Box(modifier = modifier.fillMaxSize()) {
        if (visiblePins.isNotEmpty()) {
            // Invisible right-edge swipe trigger: inward horizontal swipe opens the primary pinned reference
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight(0.75f)
                    .width(22.dp)
                    .pointerInput(visiblePins.first().id) {
                        var accumulatedDx = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { accumulatedDx = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                accumulatedDx += dragAmount
                                if (accumulatedDx < -52f && peeked == null) {
                                    change.consume()
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    peeked = visiblePins.first()
                                }
                            },
                        )
                    },
            )

            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
            ) {
                visiblePins.take(3).forEach { pin ->
                    Surface(
                        shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp, topEnd = 6.dp, bottomEnd = 6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                        modifier = Modifier
                            .widthIn(max = 120.dp)
                            .pointerInput(pin.id) {
                                detectTapGestures(
                                    onPress = {
                                        val start = System.currentTimeMillis()
                                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        peeked = pin
                                        tryAwaitRelease()
                                        // Long press = peek while held; short tap = latch open.
                                        if (System.currentTimeMillis() - start > PEEK_HOLD_MS) peeked = null
                                    },
                                )
                            },
                    ) {
                        Text(
                            text = pin.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        peeked?.let { pin ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.78f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { peeked = null },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(Color.Black),
                ) {
                    ZoomableReaderPage(
                        documentKey = documentKey,
                        pageIndex = pin.pageIndex,
                        engine = engine,
                        scaleType = ReaderScaleType.FIT_PAGE,
                        isCurrentPage = true,
                        onLeftZoneTap = {},
                        onCenterZoneTap = {},
                        onRightZoneTap = {},
                        isRtl = isRtl,
                        smartDark = smartDark,
                        paperTint = paperTint,
                    )
                    Row(modifier = Modifier.align(Alignment.TopStart).padding(12.dp)) {
                        Surface(shape = RoundedCornerShape(50), color = Color.Black.copy(alpha = 0.6f)) {
                            Text(
                                text = "${pin.label} • pag. ${pin.pageIndex + 1}",
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val PEEK_HOLD_MS = 350L
