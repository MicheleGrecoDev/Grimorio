package com.grimorio.feature.details

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.app.ui.components.GrimorioCircleIconButton
import com.grimorio.app.ui.components.GrimorioOverlineLabel
import com.grimorio.app.ui.components.GrimorioPrimaryPillButton
import com.grimorio.app.ui.components.GrimorioTopBar
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.app.ui.theme.GrimorioShapes
import com.grimorio.app.ui.theme.GrimorioTypeTokens
import com.grimorio.app.ui.theme.LocalIsDarkTheme
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.app.ui.theme.rememberBoundsTransform
import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.Bookmark
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.ReadingStatus
import com.grimorio.core.model.util.italianLabel
import com.grimorio.core.model.util.readableLocation
import com.grimorio.feature.glossary.SeriesGlossarySheet
import com.grimorio.feature.history.ClearItemHistoryDialog
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun DetailsRoute(
    itemId: Long,
    sharedOrigin: String,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onNavigateBack: () -> Unit,
    onOpenReader: (itemId: Long, initialPage: Int?) -> Unit,
    onOpenScrapbook: () -> Unit = {},
) {
    val container = LocalAppContainer.current
    val appContext = LocalContext.current.applicationContext
    val viewModel: DetailsViewModel = viewModel(key = "details_$itemId") {
        DetailsViewModel(
            appContext = appContext,
            libraryDao = container.libraryDao,
            readingProgressDao = container.readingProgressDao,
            bookmarkDao = container.bookmarkDao,
            readingHistoryDao = container.readingHistoryDao,
            scrapbookDao = container.scrapbookDao,
            coverCacheManager = container.coverCacheManager,
            engineFactory = container.readerEngineFactory,
        )
    }
    LaunchedEffect(itemId) {
        viewModel.bindItemId(itemId)
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    DetailsScreen(
        uiState = uiState,
        sharedTransitionKey = "cover_${sharedOrigin}_$itemId",
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        onNavigateBack = onNavigateBack,
        onOpenReader = { page -> onOpenReader(itemId, page) },
        onOpenScrapbook = onOpenScrapbook,
        onToggleCompleted = viewModel::toggleCompletedStatus,
        onSetStatus = viewModel::setReadingStatus,
        onClearHistory = viewModel::clearItemHistory,
        onSaveMetadata = viewModel::saveMetadataOverrides,
        onDeleteBookmark = viewModel::deleteBookmark,
        onFeedbackShown = viewModel::consumeFeedbackMessage,
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalSharedTransitionApi::class,
    ExperimentalLayoutApi::class,
)
@Composable
fun DetailsScreen(
    uiState: DetailsUiState,
    sharedTransitionKey: String,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onNavigateBack: () -> Unit,
    onOpenReader: (initialPage: Int?) -> Unit,
    onOpenScrapbook: () -> Unit = {},
    onToggleCompleted: () -> Unit,
    onSetStatus: (ReadingStatus) -> Unit,
    onClearHistory: (resetProgress: Boolean) -> Unit,
    onSaveMetadata: (
        title: String,
        author: String,
        seriesName: String,
        volumeText: String,
        category: BookCategory,
        newCoverUri: Uri?,
    ) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onFeedbackShown: () -> Unit,
) {
    val item = uiState.item
    val isDark = LocalIsDarkTheme.current
    val userPrefs = LocalUserPreferences.current
    val useCoverColors = userPrefs.dynamicCoverColors
    val highContrast = userPrefs.highContrast
    val cardBorder = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null
    val baseScheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current

    var extractedSeeds by remember { mutableStateOf<CoverPaletteGenerator.ExtractedSeedColors?>(null) }
    LaunchedEffect(item?.coverCachePath, useCoverColors) {
        extractedSeeds = if (useCoverColors) {
            CoverPaletteGenerator.extractSeeds(item?.coverCachePath)
        } else {
            null
        }
    }

    val dynamicCoverScheme = remember(baseScheme, extractedSeeds, isDark) {
        val seeds = extractedSeeds
        if (seeds != null) {
            CoverPaletteGenerator.applySeedsToScheme(baseScheme, seeds, isDark)
        } else {
            baseScheme
        }
    }

    var showMetadataEditor by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showGlossarySheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onFeedbackShown()
    }

    val inheritedShapes = MaterialTheme.shapes
    val inheritedTypography = MaterialTheme.typography
    val inheritedMotion = MaterialTheme.motionScheme

    MaterialExpressiveTheme(
        colorScheme = dynamicCoverScheme,
        motionScheme = inheritedMotion,
        shapes = inheritedShapes,
        typography = inheritedTypography,
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                GrimorioTopBar(
                    title = "Scheda contenuto",
                    onNavigateBack = onNavigateBack,
                    trailingContent = if (item != null) {
                        {
                            GrimorioCircleIconButton(
                                icon = GrimorioIcons.Edit,
                                contentDescription = "Modifica metadati",
                                onClick = { showMetadataEditor = true },
                            )
                        }
                    } else {
                        null
                    },
                )
            },
            bottomBar = {
                if (!uiState.isLoading && item != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                            ) {
                                GrimorioPrimaryPillButton(
                                    text = "Apri nel lettore →",
                                    onClick = { onOpenReader(null) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            if (uiState.isLoading || item == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            } else {
                val progress = item.progress
                val totalPages = progress?.totalPages ?: 0
                val pagesMiniValue = when {
                    totalPages > 0 && item.readingStatus == ReadingStatus.COMPLETED -> "$totalPages / $totalPages"
                    totalPages > 0 && item.readingStatus == ReadingStatus.READING -> "${(progress?.currentPage ?: 0) + 1} / $totalPages"
                    totalPages > 0 -> "$totalPages"
                    else -> "—"
                }
                val progressPctValue = when (item.readingStatus) {
                    ReadingStatus.COMPLETED -> "100 %"
                    ReadingStatus.READING -> "${((progress?.progressPercent ?: 0f) * 100f).roundToInt().coerceIn(0, 100)} %"
                    ReadingStatus.UNREAD -> "0 %"
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(innerPadding)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    // 1. Hero Copertina: Grande riquadro lavanda chiaro che incornicia al centro la copertina
                    Card(
                        shape = GrimorioShapes.HeroCard,
                        border = cardBorder,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 26.dp, horizontal = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            with(sharedTransitionScope) {
                                Box(
                                    modifier = Modifier
                                        .width(152.dp)
                                        .aspectRatio(0.70f)
                                        .shadow(elevation = 10.dp, shape = GrimorioShapes.CoverInner, clip = false)
                                        .clip(GrimorioShapes.CoverInner)
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .then(
                                            if (highContrast) {
                                                Modifier.border(1.dp, MaterialTheme.colorScheme.outline, GrimorioShapes.CoverInner)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .sharedElement(
                                            rememberSharedContentState(key = sharedTransitionKey),
                                            animatedVisibilityScope = animatedVisibilityScope,
                                            boundsTransform = rememberBoundsTransform(),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (!item.coverCachePath.isNullOrBlank()) {
                                        AsyncImage(
                                            model = File(item.coverCachePath),
                                            contentDescription = item.talkBackDescription(),
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(12.dp),
                                        ) {
                                            Icon(
                                                imageVector = GrimorioIcons.AutoStories,
                                                contentDescription = null,
                                                modifier = Modifier.size(38.dp),
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                            Text(
                                                text = "COPERTINA",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 1.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Intestazione: Titolo grande e audace + etichetta piccola uppercase AUTORE
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        val authorLabel = buildList {
                            item.author?.takeIf { it.isNotBlank() }?.let { add(it) }
                            item.seriesName?.takeIf { it.isNotBlank() }?.let { s ->
                                val volStr = item.volumeNumber?.let { vol ->
                                    val clean = if (vol == vol.toInt().toFloat()) vol.toInt().toString() else vol.toString()
                                    "$s · VOL. $clean"
                                } ?: s
                                add(volStr)
                            }
                        }.joinToString("  •  ").ifBlank {
                            when (item.category) {
                                BookCategory.MANGA -> "MANGA · ${item.displayFolderName}"
                                BookCategory.COMIC -> "COMIC · ${item.displayFolderName}"
                                BookCategory.BOOK -> "LIBRO · ${item.displayFolderName}"
                            }
                        }

                        GrimorioOverlineLabel(
                            text = authorLabel,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    // 3. Griglia 3 Mini-Card Info (FORMATO | PAGINE | AVANZAMENTO)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MiniInfoCard(
                            label = "FORMATO",
                            value = item.format.name,
                            border = cardBorder,
                            modifier = Modifier.weight(1f),
                        )
                        MiniInfoCard(
                            label = "PAGINE",
                            value = pagesMiniValue,
                            border = cardBorder,
                            modifier = Modifier.weight(1f),
                        )
                        MiniInfoCard(
                            label = "AVANZAMENTO",
                            value = progressPctValue,
                            border = cardBorder,
                            highlightValue = true,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    // 4. Box Descrizione (trama/dettagli, tempo di lettura stimato, percorso SAF)
                    Card(
                        shape = GrimorioShapes.ListCard,
                        border = cardBorder,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GrimorioOverlineLabel(
                                text = "DESCRIZIONE",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            val categoryDesc = when (item.category) {
                                BookCategory.BOOK -> "Libro singolo"
                                BookCategory.COMIC -> "Volume Comic"
                                BookCategory.MANGA -> "Volume Manga"
                            }

                            Text(
                                text = "$categoryDesc in formato ${item.format.name} · ${uiState.pageCounterLabel}.",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )

                            Text(
                                text = "Tempo di lettura: ${uiState.readingTimeLabel}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            SelectionContainer {
                                Text(
                                    text = "Percorso SAF: ${item.readableLocation()}\nFile: ${item.fileName} (${formatBytes(item.fileSize)})" +
                                        if (item.isUserEdited) " · Metadati personalizzati" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // 5. Stato di lettura & Azioni avanzate preservate nello stesso stile a card e pillole
                    Card(
                        shape = GrimorioShapes.ListCard,
                        border = cardBorder,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            GrimorioOverlineLabel(
                                text = "STATO E STRUMENTI",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ReadingStatus.entries.forEach { status ->
                                    val selected = item.readingStatus == status
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                            onSetStatus(status)
                                        },
                                        shape = CircleShape,
                                        label = {
                                            Text(
                                                text = status.italianLabel(),
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                        ),
                                        border = null,
                                    )
                                }
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                DetailToolPill(
                                    icon = GrimorioIcons.CheckCircle,
                                    label = if (item.readingStatus == ReadingStatus.COMPLETED) "Letto ✓" else "Segna letto",
                                    onClick = onToggleCompleted,
                                )
                                DetailToolPill(
                                    icon = GrimorioIcons.Notes,
                                    label = "Glossario Serie",
                                    onClick = { showGlossarySheet = true },
                                )
                                if (uiState.scrapbookEntries.isNotEmpty()) {
                                    DetailToolPill(
                                        icon = GrimorioIcons.ContentCut,
                                        label = "Scrapbook (${uiState.scrapbookEntries.size})",
                                        onClick = onOpenScrapbook,
                                    )
                                }
                                DetailToolPill(
                                    icon = GrimorioIcons.Edit,
                                    label = "Metadati",
                                    onClick = { showMetadataEditor = true },
                                )
                                DetailToolPill(
                                    icon = GrimorioIcons.DeleteOutline,
                                    label = "Azzera cronologia",
                                    onClick = { showClearHistoryDialog = true },
                                )
                            }
                        }
                    }

                    // 6. Segnalibri salvati
                    if (uiState.bookmarks.isNotEmpty()) {
                        BookmarksSection(
                            bookmarks = uiState.bookmarks,
                            cardBorder = cardBorder,
                            onBookmarkClick = { pageIndex -> onOpenReader(pageIndex) },
                            onDeleteBookmark = onDeleteBookmark,
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (showClearHistoryDialog) {
                    ClearItemHistoryDialog(
                        itemTitle = item.title,
                        onConfirm = { reset ->
                            showClearHistoryDialog = false
                            onClearHistory(reset)
                        },
                        onDismiss = { showClearHistoryDialog = false },
                    )
                }

                if (showMetadataEditor) {
                    MetadataEditorBottomSheet(
                        item = item,
                        isSaving = uiState.isSavingEdits,
                        onDismiss = { showMetadataEditor = false },
                        onSave = { title, author, series, vol, category, coverUri ->
                            onSaveMetadata(title, author, series, vol, category, coverUri)
                            showMetadataEditor = false
                        },
                    )
                }

                if (showGlossarySheet) {
                    SeriesGlossarySheet(
                        seriesFolderPath = item.folderPath,
                        seriesDisplayName = item.seriesName ?: item.displayFolderName,
                        onDismiss = { showGlossarySheet = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniInfoCard(
    label: String,
    value: String,
    border: BorderStroke?,
    modifier: Modifier = Modifier,
    highlightValue: Boolean = false,
) {
    Card(
        shape = GrimorioShapes.MiniInfoCard,
        border = border,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.merge(GrimorioTypeTokens.MiniCardLabel),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = if (highlightValue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DetailToolPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun BookmarksSection(
    bookmarks: List<Bookmark>,
    cardBorder: BorderStroke?,
    onBookmarkClick: (Int) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
) {
    Card(
        shape = GrimorioShapes.ListCard,
        border = cardBorder,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(vertical = 10.dp)) {
            GrimorioOverlineLabel(
                text = "SEGNALIBRI (${bookmarks.size})",
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
            )
            bookmarks.forEach { bookmark ->
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    leadingContent = {
                        Icon(
                            imageVector = GrimorioIcons.BookmarkFilled,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    headlineContent = {
                        Text(
                            text = "Pagina ${bookmark.pageIndex + 1}",
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    supportingContent = bookmark.note?.takeIf { it.isNotBlank() }?.let { note ->
                        { Text(note) }
                    },
                    trailingContent = {
                        IconButton(onClick = { onDeleteBookmark(bookmark.id) }) {
                            Icon(
                                imageVector = GrimorioIcons.DeleteOutline,
                                contentDescription = "Rimuovi segnalibro",
                            )
                        }
                    },
                    modifier = Modifier.clickable { onBookmarkClick(bookmark.pageIndex) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MetadataEditorBottomSheet(
    item: LibraryItem,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        author: String,
        seriesName: String,
        volumeText: String,
        category: BookCategory,
        newCoverUri: Uri?,
    ) -> Unit,
) {
    var title by remember(item.id) { mutableStateOf(item.title) }
    var author by remember(item.id) { mutableStateOf(item.author.orEmpty()) }
    var seriesName by remember(item.id) { mutableStateOf(item.seriesName.orEmpty()) }
    var volumeText by remember(item.id) {
        mutableStateOf(
            item.volumeNumber?.let { vol ->
                if (vol == vol.toInt().toFloat()) vol.toInt().toString() else vol.toString()
            }.orEmpty(),
        )
    }
    var category by remember(item.id) { mutableStateOf(item.category) }
    var pickedCoverUri by remember { mutableStateOf<Uri?>(null) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
        onResult = { uri -> if (uri != null) pickedCoverUri = uri },
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Modifica Metadati",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
            )

            Text(
                text = "Le modifiche vengono salvate nel database locale di Grimorio senza alterare il file originale.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 64.dp, height = 92.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    val previewModel: Any? = pickedCoverUri ?: item.coverCachePath?.let(::File)
                    if (previewModel != null) {
                        AsyncImage(
                            model = previewModel,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(GrimorioIcons.Image, contentDescription = null)
                    }
                }

                AssistChip(
                    onClick = { imagePickerLauncher.launch("image/*") },
                    shape = CircleShape,
                    leadingIcon = {
                        Icon(
                            imageVector = GrimorioIcons.Image,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    label = {
                        Text(
                            text = if (pickedCoverUri != null) {
                                "Nuova copertina selezionata ✓"
                            } else {
                                "Scegli copertina dalla galleria"
                            },
                        )
                    },
                )
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Titolo") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = author,
                onValueChange = { author = it },
                label = { Text("Autore / Scrittore") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = seriesName,
                    onValueChange = { seriesName = it },
                    label = { Text("Serie") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1.7f),
                )
                OutlinedTextField(
                    value = volumeText,
                    onValueChange = { volumeText = it },
                    label = { Text("Volume") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }

            Text(
                text = "Categoria",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BookCategory.entries.forEach { entry ->
                    FilterChip(
                        selected = category == entry,
                        onClick = { category = entry },
                        shape = CircleShape,
                        label = {
                            Text(
                                when (entry) {
                                    BookCategory.MANGA -> "Manga"
                                    BookCategory.COMIC -> "Comic"
                                    BookCategory.BOOK -> "Libro"
                                },
                            )
                        },
                    )
                }
            }

            Button(
                onClick = {
                    onSave(title, author, seriesName, volumeText, category, pickedCoverUri)
                },
                enabled = !isSaving,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
            ) {
                Text(
                    text = "Salva modifiche",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.ITALY, "%.1f MB", mb)
    } else {
        String.format(Locale.ITALY, "%.0f KB", bytes.toDouble() / 1024.0)
    }
}
