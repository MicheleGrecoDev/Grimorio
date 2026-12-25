package com.grimorio.feature.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.core.model.ScrapbookEntryType
import com.grimorio.engine.api.NormalizedRect
import com.grimorio.engine.api.PageDimensions
import com.grimorio.engine.api.ReaderEngine
import com.grimorio.engine.api.coil.ReaderPageRequest
import com.grimorio.engine.image.PanelCache
import kotlin.math.hypot

/**
 * In-Reader Scrapbook Capture Sheet supporting:
 * - [ScrapbookEntryType.IMAGE_CROP]: interactive draggable vignette crop rectangle + auto-detected panel presets.
 * - [ScrapbookEntryType.FULL_PAGE]: full page snapshot.
 * - [ScrapbookEntryType.TEXT_QUOTE]: literary quote + page reference.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScrapbookCaptureSheet(
    documentKey: String,
    pageIndex: Int,
    engine: ReaderEngine,
    isRtl: Boolean,
    onSaveFullPage: (note: String?) -> Unit,
    onSaveCrop: (cropRect: NormalizedRect, note: String?) -> Unit,
    onSaveQuote: (quoteText: String, note: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by remember { mutableStateOf(ScrapbookEntryType.IMAGE_CROP) }
    var note by remember { mutableStateOf("") }
    var quoteText by remember { mutableStateOf("") }

    var pageDims by remember(documentKey, pageIndex) {
        mutableStateOf(PageDimensions(1000, 1414))
    }
    var detectedPanels by remember(documentKey, pageIndex) {
        mutableStateOf<List<NormalizedRect>>(emptyList())
    }

    var cropLeft by remember { mutableFloatStateOf(0.12f) }
    var cropTop by remember { mutableFloatStateOf(0.15f) }
    var cropRight by remember { mutableFloatStateOf(0.88f) }
    var cropBottom by remember { mutableFloatStateOf(0.65f) }

    LaunchedEffect(documentKey, pageIndex, isRtl) {
        runCatching { engine.getPageDimensions(pageIndex) }
            .onSuccess { pageDims = it }
        val panels = PanelCache.panelsFor(engine, documentKey, pageIndex, isRtl)
        detectedPanels = panels
        if (panels.isNotEmpty()) {
            val first = panels.first()
            cropLeft = first.left
            cropTop = first.top
            cropRight = first.right
            cropBottom = first.bottom
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Salva nello Scrapbook • Pag. ${pageIndex + 1}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
            )

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val tabs = listOf(
                    ScrapbookEntryType.IMAGE_CROP to "Vignetta",
                    ScrapbookEntryType.FULL_PAGE to "Pagina",
                    ScrapbookEntryType.TEXT_QUOTE to "Citazione",
                )
                tabs.forEachIndexed { idx, (entryType, label) ->
                    SegmentedButton(
                        selected = mode == entryType,
                        onClick = { mode = entryType },
                        shape = SegmentedButtonDefaults.itemShape(idx, tabs.size),
                        label = { Text(label, maxLines = 1) },
                    )
                }
            }

            when (mode) {
                ScrapbookEntryType.IMAGE_CROP -> {
                    if (detectedPanels.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            detectedPanels.forEachIndexed { idx, rect ->
                                AssistChip(
                                    onClick = {
                                        cropLeft = rect.left
                                        cropTop = rect.top
                                        cropRight = rect.right
                                        cropBottom = rect.bottom
                                    },
                                    shape = CircleShape,
                                    label = { Text("Vignetta ${idx + 1}") },
                                )
                            }
                        }
                    }

                    Text(
                        text = "Trascina gli angoli del riquadro per ritagliare l'area desiderata:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val density = LocalDensity.current
                        BoxWithConstraints(
                            modifier = Modifier
                                .aspectRatio(pageDims.aspectRatio.coerceIn(0.45f, 1.8f))
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.Black),
                        ) {
                            val boxW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                            val boxH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

                            val request = remember(documentKey, pageIndex, engine) {
                                ReaderPageRequest(documentKey, pageIndex, engine)
                            }
                            AsyncImage(
                                model = request,
                                contentDescription = null,
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize(),
                            )

                            // Interactive crop handles overlay
                            var draggingCorner by remember { mutableStateOf(0) } // 1=TL, 2=BR, 3=MOVE
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(boxW, boxH) {
                                        detectDragGestures(
                                            onDragStart = { start ->
                                                val tl = Offset(cropLeft * boxW, cropTop * boxH)
                                                val br = Offset(cropRight * boxW, cropBottom * boxH)
                                                val dTl = hypot(start.x - tl.x, start.y - tl.y)
                                                val dBr = hypot(start.x - br.x, start.y - br.y)
                                                draggingCorner = when {
                                                    dTl <= 72f && dTl <= dBr -> 1
                                                    dBr <= 72f -> 2
                                                    start.x in tl.x..br.x && start.y in tl.y..br.y -> 3
                                                    dTl < dBr -> 1
                                                    else -> 2
                                                }
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                val dx = dragAmount.x / boxW
                                                val dy = dragAmount.y / boxH
                                                when (draggingCorner) {
                                                    1 -> {
                                                        cropLeft = (cropLeft + dx).coerceIn(0f, cropRight - 0.08f)
                                                        cropTop = (cropTop + dy).coerceIn(0f, cropBottom - 0.08f)
                                                    }
                                                    2 -> {
                                                        cropRight = (cropRight + dx).coerceIn(cropLeft + 0.08f, 1f)
                                                        cropBottom = (cropBottom + dy).coerceIn(cropTop + 0.08f, 1f)
                                                    }
                                                    3 -> {
                                                        val w = cropRight - cropLeft
                                                        val h = cropBottom - cropTop
                                                        val nl = (cropLeft + dx).coerceIn(0f, 1f - w)
                                                        val nt = (cropTop + dy).coerceIn(0f, 1f - h)
                                                        cropLeft = nl
                                                        cropTop = nt
                                                        cropRight = nl + w
                                                        cropBottom = nt + h
                                                    }
                                                }
                                            },
                                        )
                                    },
                            ) {
                                val lx = cropLeft * size.width
                                val ty = cropTop * size.height
                                val rx = cropRight * size.width
                                val by = cropBottom * size.height
                                val scrim = Color.Black.copy(alpha = 0.55f)

                                // 4 darkened outer bands
                                drawRect(scrim, Offset.Zero, Size(size.width, ty))
                                drawRect(scrim, Offset(0f, by), Size(size.width, size.height - by))
                                drawRect(scrim, Offset(0f, ty), Size(lx, by - ty))
                                drawRect(scrim, Offset(rx, ty), Size(size.width - rx, by - ty))

                                // Selection frame & corner handles
                                drawRect(
                                    color = primaryColor,
                                    topLeft = Offset(lx, ty),
                                    size = Size(rx - lx, by - ty),
                                    style = Stroke(width = 3.dp.toPx()),
                                )
                                drawCircle(primaryColor, radius = 10.dp.toPx(), center = Offset(lx, ty))
                                drawCircle(Color.White, radius = 5.dp.toPx(), center = Offset(lx, ty))
                                drawCircle(primaryColor, radius = 10.dp.toPx(), center = Offset(rx, by))
                                drawCircle(Color.White, radius = 5.dp.toPx(), center = Offset(rx, by))
                            }
                        }
                    }
                }

                ScrapbookEntryType.FULL_PAGE -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val request = remember(documentKey, pageIndex, engine) {
                            ReaderPageRequest(documentKey, pageIndex, engine)
                        }
                        AsyncImage(
                            model = request,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(16.dp)),
                        )
                    }
                }

                ScrapbookEntryType.TEXT_QUOTE -> {
                    OutlinedTextField(
                        value = quoteText,
                        onValueChange = { quoteText = it },
                        label = { Text("Citazione testuale") },
                        placeholder = { Text("Trascrivi o incolla la frase da conservare…") },
                        minLines = 3,
                        maxLines = 6,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Nota personale (facoltativa)") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            val canSave = mode != ScrapbookEntryType.TEXT_QUOTE || quoteText.isNotBlank()
            Button(
                enabled = canSave,
                shape = CircleShape,
                onClick = {
                    val cleanNote = note.trim().takeIf { it.isNotBlank() }
                    when (mode) {
                        ScrapbookEntryType.FULL_PAGE -> onSaveFullPage(cleanNote)
                        ScrapbookEntryType.IMAGE_CROP -> onSaveCrop(
                            NormalizedRect(cropLeft, cropTop, cropRight, cropBottom).clamped(),
                            cleanNote,
                        )
                        ScrapbookEntryType.TEXT_QUOTE -> onSaveQuote(quoteText.trim(), cleanNote)
                    }
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
            ) {
                Icon(GrimorioIcons.ContentCut, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("Salva nello Scrapbook", fontWeight = FontWeight.ExtraBold)
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}
