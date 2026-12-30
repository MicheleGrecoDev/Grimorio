package com.grimorio.feature.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.app.ui.theme.GrimorioShapes
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.core.database.entity.TextHighlightEntity
import com.grimorio.core.model.BookFormat
import com.grimorio.core.model.ReaderScaleType
import com.grimorio.core.preferences.TapZonePreset
import com.grimorio.engine.api.TextCapableReaderEngine

private sealed interface ExtractedPageState {
    data object Loading : ExtractedPageState
    data class Ready(val paragraphs: List<String>) : ExtractedPageState
}

/**
 * Suppresses Android's stock floating ActionMode popup so Grimorio's custom 3-action
 * Material 3 Expressive context bar (`Evidenzia` · `Copia` · `Dizionario / Traduci`)
 * owns text selection cleanly without overlapping menus.
 */
private object SuppressedSystemTextToolbar : TextToolbar {
    override var status: TextToolbarStatus = TextToolbarStatus.Hidden

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) {
        status = TextToolbarStatus.Shown
    }

    override fun hide() {
        status = TextToolbarStatus.Hidden
    }
}

/**
 * Interactive offline text page for EPUB, PDF, MOBI, and AZW3:
 * - Supports native long-press word & phrase selection with draggable handles (`readOnly = true`, no IME popup).
 * - Renders existing Room [TextHighlightEntity] spans directly on the page text.
 * - Displays a quick 3-action contextual menu on selection:
 *   1. **Evidenzia** (saves locally in Room tied to item & page)
 *   2. **Copia** (copies to system clipboard)
 *   3. **Dizionario / Traduci** (launches offline `ACTION_PROCESS_TEXT` or `ACTION_SEND` intent)
 * - Automatically falls back to [ZoomableReaderPage] on cover/illustration-only pages in EPUB/MOBI/AZW3.
 */
@Composable
fun InteractiveTextReaderPage(
    documentKey: String,
    pageIndex: Int,
    totalPages: Int,
    format: BookFormat?,
    engine: TextCapableReaderEngine,
    isCurrentPage: Boolean,
    pageHighlights: List<TextHighlightEntity>,
    canSaveHighlights: Boolean,
    scaleType: ReaderScaleType,
    isRtl: Boolean,
    autoCrop: Boolean,
    smartDark: Boolean,
    paperTint: Color?,
    smartPanel: Boolean,
    tapZonePreset: TapZonePreset,
    autoFitDoubleSpreads: Boolean,
    onLeftZoneTap: () -> Unit,
    onCenterZoneTap: () -> Unit,
    onRightZoneTap: () -> Unit,
    onSaveHighlight: (pageIndex: Int, selectedText: String, startOffset: Int, endOffset: Int) -> Unit,
    onFeedbackMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val userPrefs = LocalUserPreferences.current

    val extractedState by produceState<ExtractedPageState>(
        initialValue = ExtractedPageState.Loading,
        key1 = documentKey,
        key2 = pageIndex,
    ) {
        val blocks = runCatching { engine.extractPageTextBlocks(pageIndex) }.getOrDefault(emptyList())
        value = ExtractedPageState.Ready(blocks)
    }

    when (val state = extractedState) {
        ExtractedPageState.Loading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(32.dp))
            }
        }
        is ExtractedPageState.Ready -> {
            if (state.paragraphs.isEmpty()) {
                if (format != BookFormat.PDF) {
                    // Cover or full-page illustration inside an EPUB/MOBI/AZW3: render image page seamlessly
                    ZoomableReaderPage(
                        documentKey = documentKey,
                        pageIndex = pageIndex,
                        engine = engine,
                        scaleType = scaleType,
                        isCurrentPage = isCurrentPage,
                        isRtl = isRtl,
                        autoCrop = autoCrop,
                        smartDark = smartDark,
                        paperTint = paperTint,
                        smartPanel = smartPanel,
                        tapZonePreset = tapZonePreset,
                        autoFitDoubleSpreads = autoFitDoubleSpreads,
                        onLeftZoneTap = onLeftZoneTap,
                        onCenterZoneTap = onCenterZoneTap,
                        onRightZoneTap = onRightZoneTap,
                        modifier = modifier,
                    )
                } else {
                    // Scanned image-only PDF page in "Testo" mode
                    Box(
                        modifier = modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onCenterZoneTap,
                            )
                            .padding(28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = GrimorioIcons.Image,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp),
                            )
                            Text(
                                text = "Questa pagina PDF è un'immagine priva di livello testuale selezionabile.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Passa a \"Tavole\" nella barra superiore per visualizzare la scansione originale.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                val fullText = remember(state.paragraphs) {
                    state.paragraphs.joinToString("\n\n")
                }

                var fieldValue by remember(documentKey, pageIndex, fullText) {
                    mutableStateOf(TextFieldValue(text = fullText, selection = TextRange.Zero))
                }

                LaunchedEffect(isCurrentPage) {
                    if (!isCurrentPage && !fieldValue.selection.collapsed) {
                        fieldValue = fieldValue.copy(selection = TextRange.Zero)
                    }
                }

                val selMin = fieldValue.selection.min.coerceIn(0, fullText.length)
                val selMax = fieldValue.selection.max.coerceIn(selMin, fullText.length)
                val selectedPhrase = if (selMax > selMin) {
                    fullText.substring(selMin, selMax).trim()
                } else {
                    ""
                }
                val hasActiveSelection = selectedPhrase.isNotEmpty()

                BackHandler(enabled = isCurrentPage && hasActiveSelection) {
                    fieldValue = fieldValue.copy(selection = TextRange.Zero)
                }

                val baseSurface = MaterialTheme.colorScheme.surface
                val isDarkBg = baseSurface.luminance() < 0.45f
                val pageBg = if (!isDarkBg && paperTint != null) {
                    paperTint.copy(alpha = 0.28f)
                } else {
                    baseSurface
                }
                val textColor = MaterialTheme.colorScheme.onSurface
                val highlightSpanBg = if (isDarkBg) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.36f)
                } else {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                }

                val highlightTransformation = remember(fullText, pageHighlights, highlightSpanBg) {
                    VisualTransformation { raw ->
                        val builder = AnnotatedString.Builder(raw.text)
                        for (hl in pageHighlights) {
                            val start = hl.startOffset.coerceIn(0, raw.text.length)
                            val end = hl.endOffset.coerceIn(start, raw.text.length)
                            if (end > start && raw.text.substring(start, end) == hl.selectedText) {
                                builder.addStyle(
                                    SpanStyle(
                                        background = highlightSpanBg,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    start = start,
                                    end = end,
                                )
                            } else if (hl.selectedText.isNotBlank()) {
                                val fallbackIdx = raw.text.indexOf(hl.selectedText)
                                if (fallbackIdx >= 0) {
                                    builder.addStyle(
                                        SpanStyle(
                                            background = highlightSpanBg,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        start = fallbackIdx,
                                        end = (fallbackIdx + hl.selectedText.length).coerceAtMost(raw.text.length),
                                    )
                                }
                            }
                        }
                        TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
                    }
                }

                val fontScale = userPrefs.uiTextScale.factor
                val bodyFontFamily = if (userPrefs.accessibleFont) FontFamily.SansSerif else FontFamily.Serif

                Box(
                    modifier = modifier
                        .fillMaxSize()
                        .background(pageBg),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 22.dp, vertical = 18.dp),
                    ) {
                        // Top subtle tap header (toggles HUD / clears selection)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    if (hasActiveSelection) {
                                        fieldValue = fieldValue.copy(selection = TextRange.Zero)
                                    } else {
                                        onCenterZoneTap()
                                    }
                                }
                                .padding(bottom = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Tieni premuto su una parola per evidenziare o tradurre",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            )
                            Text(
                                text = "${pageIndex + 1} / $totalPages",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (hasActiveSelection) {
                            Spacer(modifier = Modifier.height(52.dp))
                        }

                        CompositionLocalProvider(LocalTextToolbar provides SuppressedSystemTextToolbar) {
                            BasicTextField(
                                value = fieldValue,
                                onValueChange = { updated ->
                                    // Preserve immutable page text; accept only selection changes
                                    fieldValue = updated.copy(text = fullText)
                                },
                                readOnly = true,
                                cursorBrush = SolidColor(Color.Transparent),
                                visualTransformation = highlightTransformation,
                                textStyle = TextStyle(
                                    color = textColor,
                                    fontSize = (17.5f * fontScale).sp,
                                    lineHeight = (27f * fontScale).sp,
                                    fontFamily = bodyFontFamily,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        // Bottom tap area so tapping empty space below short pages toggles HUD
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    if (hasActiveSelection) {
                                        fieldValue = fieldValue.copy(selection = TextRange.Zero)
                                    } else {
                                        onCenterZoneTap()
                                    }
                                },
                        )
                    }

                    // ───────── Menu Contestuale Rapido (Evidenzia · Copia · Dizionario / Traduci) ─────────
                    AnimatedVisibility(
                        visible = hasActiveSelection,
                        enter = slideInVertically(initialOffsetY = { -it / 2 }) + fadeIn(),
                        exit = slideOutVertically(targetOffsetY = { -it / 2 }) + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        QuickTextSelectionMenu(
                            canSaveHighlights = canSaveHighlights,
                            onHighlight = {
                                if (selectedPhrase.isNotEmpty()) {
                                    onSaveHighlight(pageIndex, selectedPhrase, selMin, selMax)
                                }
                                fieldValue = fieldValue.copy(selection = TextRange.Zero)
                            },
                            onCopy = {
                                copyTextToClipboard(context, selectedPhrase)
                                fieldValue = fieldValue.copy(selection = TextRange.Zero)
                                onFeedbackMessage("Testo copiato negli appunti")
                            },
                            onDictionaryOrTranslate = {
                                val phraseToLookup = selectedPhrase
                                fieldValue = fieldValue.copy(selection = TextRange.Zero)
                                launchOfflineDictionaryOrTranslate(
                                    context = context,
                                    selectedText = phraseToLookup,
                                    onError = onFeedbackMessage,
                                )
                            },
                            onClearSelection = {
                                fieldValue = fieldValue.copy(selection = TextRange.Zero)
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickTextSelectionMenu(
    canSaveHighlights: Boolean,
    onHighlight: () -> Unit,
    onCopy: () -> Unit,
    onDictionaryOrTranslate: () -> Unit,
    onClearSelection: () -> Unit,
) {
    val highContrast = LocalUserPreferences.current.highContrast
    Card(
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (highContrast) {
                MaterialTheme.colorScheme.outline
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            },
        ),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
    ) {
        FlowRow(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (canSaveHighlights) {
                SelectionActionPill(
                    icon = GrimorioIcons.Highlight,
                    label = "Evidenzia",
                    isPrimary = true,
                    onClick = onHighlight,
                )
            }
            SelectionActionPill(
                icon = GrimorioIcons.ContentCopy,
                label = "Copia",
                isPrimary = false,
                onClick = onCopy,
            )
            SelectionActionPill(
                icon = GrimorioIcons.Translate,
                label = "Dizionario / Traduci",
                isPrimary = false,
                onClick = onDictionaryOrTranslate,
            )
            IconButton(
                onClick = onClearSelection,
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = GrimorioIcons.Close,
                    contentDescription = "Annulla selezione",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun SelectionActionPill(
    icon: ImageVector,
    label: String,
    isPrimary: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = GrimorioShapes.Pill,
        color = if (isPrimary) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        contentColor = if (isPrimary) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurface
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

private fun copyTextToClipboard(context: Context, text: String) {
    if (text.isBlank()) return
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Grimorio", text))
}

/**
 * Launches a standard offline-compatible Android text processor (`Intent.ACTION_PROCESS_TEXT`
 * with `Intent.EXTRA_PROCESS_TEXT`), falling back to `Intent.ACTION_SEND` (`text/plain`) so any
 * installed offline dictionary or offline translator app opens immediately without internet.
 */
private fun launchOfflineDictionaryOrTranslate(
    context: Context,
    selectedText: String,
    onError: (String) -> Unit,
) {
    val trimmed = selectedText.trim()
    if (trimmed.isEmpty()) return

    val processIntent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_PROCESS_TEXT, trimmed)
        putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
    }

    val pm = context.packageManager
    val hasProcessHandlers = runCatching {
        pm.queryIntentActivities(processIntent, 0).isNotEmpty()
    }.getOrDefault(false)

    val launchResult = runCatching {
        if (hasProcessHandlers) {
            val chooser = Intent.createChooser(processIntent, "Dizionario / Traduci").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        } else {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, trimmed)
            }
            val chooser = Intent.createChooser(sendIntent, "Dizionario / Traduci").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
    }

    if (launchResult.isFailure) {
        onError("Nessun dizionario o traduttore trovato sul dispositivo.")
    }
}
