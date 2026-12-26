package com.grimorio.feature.details

import com.grimorio.app.ui.icons.GrimorioIcons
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.feature.glossary.SeriesGlossarySheet
import com.grimorio.feature.history.ClearItemHistoryDialog
import com.grimorio.app.ui.theme.LocalIsDarkTheme
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.app.ui.theme.rememberBoundsTransform
import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.Bookmark
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.ReadingStatus
import java.io.File
import java.util.Locale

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

    // Il tema annidato eredita forme, tipografia (font accessibile incluso) e movimento dal tema globale.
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
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {},
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(
                                imageVector = GrimorioIcons.ArrowBack,
                                contentDescription = "Indietro",
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0f),
                    ),
                )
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
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    MaterialTheme.colorScheme.background,
                                    MaterialTheme.colorScheme.background,
                                ),
                            ),
                        )
                        .verticalScroll(rememberScrollState())
                        .padding(innerPadding)
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    // Hero Cover + Core Metadata Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        with(sharedTransitionScope) {
                            Box(
                                modifier = Modifier
                                    .width(142.dp)
                                    .aspectRatio(0.70f)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .then(
                                        if (highContrast) {
                                            Modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(24.dp))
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
                                    Icon(
                                        imageVector = GrimorioIcons.AutoStories,
                                        contentDescription = null,
                                        modifier = Modifier.size(48.dp),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        text = when (item.category) {
                                            BookCategory.MANGA -> "MANGA"
                                            BookCategory.COMIC -> "COMIC"
                                            BookCategory.BOOK -> "LIBRO"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        text = item.format.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }

                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Black,
                            )

                            if (!item.author.isNullOrBlank()) {
                                Text(
                                    text = item.author,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }

                            val seriesInfo = buildList {
                                item.seriesName?.takeIf { it.isNotBlank() }?.let { add(it) }
                                item.volumeNumber?.let { vol ->
                                    val cleanVol = if (vol == vol.toInt().toFloat()) {
                                        vol.toInt().toString()
                                    } else {
                                        vol.toString()
                                    }
                                    add("Vol. $cleanVol")
                                }
                            }.joinToString(" • ")

                            if (seriesInfo.isNotBlank()) {
                                Text(
                                    text = seriesInfo,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // Primary Pill CTA ("Leggi" / "Continua") immediately visible above the fold
                    val progress = item.progress
                    val primaryCtaLabel = when {
                        progress != null && progress.totalPages > 0 && item.readingStatus == ReadingStatus.READING ->
                            "Continua (Pagina ${progress.currentPage + 1} di ${progress.totalPages})"
                        item.readingStatus == ReadingStatus.COMPLETED ->
                            "Rileggi volume"
                        else -> "Leggi"
                    }

                    Button(
                        onClick = { onOpenReader(null) },
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(62.dp),
                    ) {
                        Icon(
                            imageVector = GrimorioIcons.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = primaryCtaLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }

                    // Essential Progress & Time Card (always visible)
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        border = cardBorder,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Avanzamento",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = uiState.pageCounterLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                            LinearProgressIndicator(
                                progress = {
                                    when (item.readingStatus) {
                                        ReadingStatus.COMPLETED -> 1f
                                        ReadingStatus.READING -> progress?.progressPercent ?: 0f
                                        ReadingStatus.UNREAD -> 0f
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(CircleShape),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Tempo di lettura",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = uiState.readingTimeLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    ReadingLocationAndStatusCard(
                        item = item,
                        pageCounterLabel = uiState.pageCounterLabel,
                        readingTimeLabel = uiState.readingTimeLabel,
                        cardBorder = cardBorder,
                        onSetStatus = onSetStatus,
                        onClearHistory = { showClearHistoryDialog = true },
                    )

                    // Quick Actions Row: Modifica Metadati & Segna come letto
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        FilledTonalButton(
                            onClick = { showMetadataEditor = true },
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                        ) {
                            Icon(
                                imageVector = GrimorioIcons.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Modifica Metadati",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        OutlinedButton(
                            onClick = onToggleCompleted,
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                        ) {
                            Icon(
                                imageVector = GrimorioIcons.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (item.readingStatus == ReadingStatus.COMPLETED) {
                                    "Letto ✓"
                                } else {
                                    "Segna come letto"
                                },
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Series Glossary & Scrapbook quick access row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = { showGlossarySheet = true },
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        ) {
                            Icon(
                                imageVector = GrimorioIcons.Notes,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Glossario Serie",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (uiState.scrapbookEntries.isNotEmpty()) {
                            FilledTonalButton(
                                onClick = onOpenScrapbook,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                            ) {
                                Icon(
                                    imageVector = GrimorioIcons.ContentCut,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Scrapbook (${uiState.scrapbookEntries.size})",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    // Bookmarks Section
                    if (uiState.bookmarks.isNotEmpty()) {
                        BookmarksSection(
                            bookmarks = uiState.bookmarks,
                            onBookmarkClick = { pageIndex -> onOpenReader(pageIndex) },
                            onDeleteBookmark = onDeleteBookmark,
                        )
                    }

                    // File Technical Card (Non-destructive transparency)
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Dettagli file locale",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "File: ${item.fileName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Cartella: ${item.folderPath.ifBlank { "/" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Dimensione: ${formatBytes(item.fileSize)}" +
                                    if (item.isUserEdited) " • Metadati personalizzati" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))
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
private fun BookmarksSection(
    bookmarks: List<Bookmark>,
    onBookmarkClick: (Int) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Text(
                text = "Segnalibri (${bookmarks.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            bookmarks.forEach { bookmark ->
                ListItem(
                    leadingContent = {
                        Icon(
                            imageVector = GrimorioIcons.BookmarkOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    headlineContent = {
                        Text(
                            text = "Pagina ${bookmark.pageIndex + 1}",
                            fontWeight = FontWeight.SemiBold,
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
                text = "Modifica Metadati",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
            )

            Text(
                text = "Le modifiche vengono salvate nel database locale di Grimorio senza alterare il file originale.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Custom Cover Picker Row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 64.dp, height = 92.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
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
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = author,
                onValueChange = { author = it },
                label = { Text("Autore / Scrittore") },
                singleLine = true,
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
                    modifier = Modifier.weight(1.7f),
                )
                OutlinedTextField(
                    value = volumeText,
                    onValueChange = { volumeText = it },
                    label = { Text("Volume") },
                    singleLine = true,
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
