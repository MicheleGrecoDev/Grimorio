package com.grimorio.feature.reader

import com.grimorio.app.ui.icons.GrimorioIcons
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import com.grimorio.app.ui.theme.LocalReduceMotion
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.core.database.entity.PinnedReferenceEntity
import com.grimorio.core.preferences.UserPreferences
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.core.model.ReaderScaleType
import com.grimorio.core.model.ReadingDirection
import com.grimorio.engine.api.NormalizedRect
import com.grimorio.engine.api.PageDimensions
import com.grimorio.engine.api.ReaderEngine
import com.grimorio.engine.api.coil.ReaderPageRequest
import com.grimorio.feature.glossary.SeriesGlossarySheet
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun ReaderRoute(
    itemId: Long,
    initialPage: Int? = null,
    onNavigateBack: () -> Unit,
    onOpenNextInOrder: (Long) -> Unit = {},
) {
    val container = LocalAppContainer.current
    val prefsScope = rememberCoroutineScope()
    val viewModel: ReaderViewModel = viewModel(key = "reader_$itemId") {
        ReaderViewModel(
            libraryDao = container.libraryDao,
            readingProgressDao = container.readingProgressDao,
            settingsOverrideDao = container.readerSettingsOverrideDao,
            bookmarkDao = container.bookmarkDao,
            readingHistoryDao = container.readingHistoryDao,
            pinnedReferenceDao = container.pinnedReferenceDao,
            readingOrderDao = container.readingOrderDao,
            scrapbookDao = container.scrapbookDao,
            coverCacheManager = container.coverCacheManager,
            scrapbookStorageManager = container.scrapbookStorageManager,
            engineFactory = container.readerEngineFactory,
            volumeKeyController = container.volumeKeyController,
        )
    }
    LaunchedEffect(itemId, initialPage) {
        viewModel.openDocument(itemId = itemId, initialPageOverride = initialPage)
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val context = LocalContext.current
    val userPrefs = LocalUserPreferences.current
    val keepScreenOn = userPrefs.keepScreenOn && uiState.keepScreenOn

    SideEffect {
        viewModel.volumeKeyController.keysEnabled = userPrefs.volumeKeysNavigation
        viewModel.volumeKeyController.invertKeys = userPrefs.invertVolumeKeys
    }

    // Forced progress save in onPause() + hardware volume key activation lifecycle
    DisposableEffect(lifecycleOwner) {
        viewModel.volumeKeyController.isReaderActive = true
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    viewModel.volumeKeyController.isReaderActive = false
                    viewModel.flushProgressImmediately()
                }
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.volumeKeyController.isReaderActive = true
                    viewModel.onReaderResumed()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            viewModel.volumeKeyController.isReaderActive = false
            viewModel.flushProgressImmediately()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Keep screen on setting
    DisposableEffect(keepScreenOn) {
        val prev = view.keepScreenOn
        view.keepScreenOn = keepScreenOn
        onDispose {
            view.keepScreenOn = prev
        }
    }

    // Immersive Edge-to-Edge System Bars Controller
    val window = remember(context) { context.findActivity()?.window }
    LaunchedEffect(uiState.isHudVisible, window) {
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (uiState.isHudVisible) {
                controller.show(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
    DisposableEffect(window) {
        onDispose {
            if (window != null) {
                WindowCompat.getInsetsController(window, view)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    ReaderScreen(
        uiState = uiState,
        volumeEvents = viewModel.volumeKeyController.events,
        onNavigateBack = {
            viewModel.flushProgressImmediately()
            onNavigateBack()
        },
        onRetryOpen = viewModel::retryOpenDocument,
        onPageChanged = viewModel::onPageChanged,
        onToggleHud = viewModel::toggleHudVisibility,
        onToggleBookmark = viewModel::toggleBookmarkOnCurrentPage,
        onSetPageAsCover = viewModel::setCurrentPageAsCover,
        onUpdateSettings = viewModel::updateReaderSettings,
        onSnackbarShown = viewModel::consumeSnackbarMessage,
        onPinPage = viewModel::pinCurrentPage,
        onUnpinPage = viewModel::unpinPage,
        onSaveScrapbookFullPage = viewModel::saveScrapbookFullPage,
        onSaveScrapbookCrop = viewModel::saveScrapbookCrop,
        onSaveScrapbookQuote = viewModel::saveScrapbookQuote,
        onOpenNextInOrder = onOpenNextInOrder,
        onPrefsChange = { transform ->
            prefsScope.launch { container.userPreferencesRepository.update(transform) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    uiState: ReaderUiState,
    volumeEvents: kotlinx.coroutines.flow.SharedFlow<VolumePageAction>,
    onNavigateBack: () -> Unit,
    onRetryOpen: () -> Unit = {},
    onPageChanged: (Int) -> Unit,
    onToggleHud: () -> Unit,
    onToggleBookmark: () -> Unit,
    onSetPageAsCover: () -> Unit,
    onUpdateSettings: (
        direction: ReadingDirection,
        scaleType: ReaderScaleType,
        autoCrop: Boolean,
        keepScreenOn: Boolean,
        applyToFolder: Boolean,
    ) -> Unit,
    onSnackbarShown: () -> Unit,
    onPinPage: (String) -> Unit,
    onUnpinPage: (Int) -> Unit,
    onSaveScrapbookFullPage: (String?) -> Unit,
    onSaveScrapbookCrop: (NormalizedRect, String?) -> Unit,
    onSaveScrapbookQuote: (String, String?) -> Unit,
    onOpenNextInOrder: (Long) -> Unit,
    onPrefsChange: ((UserPreferences) -> UserPreferences) -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val userPrefs = LocalUserPreferences.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showGlossarySheet by remember { mutableStateOf(false) }
    var showScrapbookSheet by remember { mutableStateOf(false) }
    val paperTint = paperTintColor(userPrefs.paperTint, userPrefs.paperTintIntensity)

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onSnackbarShown()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .grayscale(userPrefs.readerGrayscale),
    ) {
        when {
            uiState.isLoading -> {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            uiState.errorMessage != null || uiState.engine == null -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(
                        imageVector = GrimorioIcons.ErrorOutline,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        text = uiState.errorMessage ?: "Errore apertura documento",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FilledTonalButton(onClick = onNavigateBack, shape = CircleShape) {
                            Text("Torna indietro", fontWeight = FontWeight.Bold)
                        }
                        Button(onClick = onRetryOpen, shape = CircleShape) {
                            Text("Riprova", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            else -> {
                val engine = uiState.engine
                val totalPages = uiState.totalPages.coerceAtLeast(1)

                if (uiState.readingDirection == ReadingDirection.VERTICAL_WEBTOON) {
                    VerticalWebtoonViewport(
                        documentKey = uiState.documentKey,
                        engine = engine,
                        totalPages = totalPages,
                        currentPage = uiState.currentPage,
                        autoCrop = uiState.autoCrop,
                        volumeEvents = volumeEvents,
                        onPageChanged = onPageChanged,
                        onCenterTap = onToggleHud,
                    )
                } else {
                    val isRtl = uiState.readingDirection == ReadingDirection.RTL
                    val pagerState = rememberPagerState(
                        initialPage = uiState.currentPage.coerceIn(0, totalPages - 1),
                        pageCount = { totalPages },
                    )

                    // Sync Pager -> ViewModel
                    LaunchedEffect(pagerState) {
                        snapshotFlow { pagerState.settledPage }
                            .distinctUntilChanged()
                            .collect { page -> onPageChanged(page) }
                    }

                    // Sync external jumps (Slider / Volume keys) -> Pager
                    LaunchedEffect(uiState.currentPage) {
                        if (pagerState.currentPage != uiState.currentPage && !pagerState.isScrollInProgress) {
                            pagerState.scrollToPage(uiState.currentPage)
                        }
                    }

                    // Hardware Volume Buttons listener
                    LaunchedEffect(volumeEvents, totalPages) {
                        volumeEvents.collect { action ->
                            val target = when (action) {
                                VolumePageAction.NEXT_PAGE -> (pagerState.currentPage + 1).coerceAtMost(totalPages - 1)
                                VolumePageAction.PREVIOUS_PAGE -> (pagerState.currentPage - 1).coerceAtLeast(0)
                            }
                            if (target != pagerState.currentPage) {
                                pagerState.moveTo(target, animated = !reduceMotion)
                            }
                        }
                    }

                    HorizontalPager(
                        state = pagerState,
                        reverseLayout = isRtl,
                        beyondViewportPageCount = 1,
                        key = { index -> "page_$index" },
                        modifier = Modifier.fillMaxSize(),
                    ) { pageIndex ->
                        ZoomableReaderPage(
                            documentKey = uiState.documentKey,
                            pageIndex = pageIndex,
                            engine = engine,
                            scaleType = uiState.scaleType,
                            isCurrentPage = pagerState.currentPage == pageIndex,
                            isRtl = isRtl,
                            autoCrop = uiState.autoCrop,
                            smartDark = userPrefs.smartDarkManga,
                            paperTint = paperTint,
                            smartPanel = userPrefs.smartPanelView,
                            tapZonePreset = userPrefs.tapZonePreset,
                            autoFitDoubleSpreads = userPrefs.autoFitDoubleSpreads,
                            onLeftZoneTap = {
                                val nextTarget = if (isRtl) {
                                    (pagerState.currentPage + 1).coerceAtMost(totalPages - 1)
                                } else {
                                    (pagerState.currentPage - 1).coerceAtLeast(0)
                                }
                                coroutineScope.launch { pagerState.moveTo(nextTarget, animated = !reduceMotion) }
                            },
                            onCenterZoneTap = onToggleHud,
                            onRightZoneTap = {
                                val nextTarget = if (isRtl) {
                                    (pagerState.currentPage - 1).coerceAtLeast(0)
                                } else {
                                    (pagerState.currentPage + 1).coerceAtMost(totalPages - 1)
                                }
                                coroutineScope.launch { pagerState.moveTo(nextTarget, animated = !reduceMotion) }
                            },
                        )
                    }
                }
            }
        }

        // Quick Peek (pinned reference pages) + "Prossimo nell'ordine"
        val peekEngine = uiState.engine
        if (peekEngine != null && uiState.readingDirection != ReadingDirection.VERTICAL_WEBTOON) {
            QuickPeekLayer(
                pins = uiState.pinnedReferences,
                currentPage = uiState.currentPage,
                documentKey = uiState.documentKey,
                engine = peekEngine,
                isRtl = uiState.readingDirection == ReadingDirection.RTL,
                smartDark = userPrefs.smartDarkManga,
                paperTint = paperTint,
            )
        }
        val nextInOrder = uiState.nextInOrder
        if (nextInOrder != null && uiState.totalPages > 0 && uiState.currentPage >= uiState.totalPages - 1) {
            androidx.compose.material3.ExtendedFloatingActionButton(
                onClick = { onOpenNextInOrder(nextInOrder.first) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp, start = 24.dp, end = 24.dp),
                shape = CircleShape,
            ) {
                Text(
                    text = "Prossimo nell'ordine: ${nextInOrder.second}",
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // Spring-Animated Top Bar HUD
        AnimatedVisibility(
            visible = uiState.isHudVisible,
            enter = if (reduceMotion) EnterTransition.None else slideInVertically(
                initialOffsetY = { -it },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) + fadeIn(),
            exit = if (reduceMotion) ExitTransition.None else slideOutVertically(
                targetOffsetY = { -it },
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
            ) + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
                border = if (userPrefs.highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = GrimorioIcons.ArrowBack,
                            contentDescription = "Chiudi lettore",
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                    ) {
                        Text(
                            text = uiState.item?.title ?: "Lettura",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (uiState.totalPages > 0) {
                            Text(
                                text = "Pagina ${uiState.currentPage + 1} di ${uiState.totalPages}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    // Action: Personal Series Glossary
                    IconButton(
                        onClick = { showGlossarySheet = true },
                        enabled = uiState.item != null,
                    ) {
                        Icon(
                            imageVector = GrimorioIcons.Notes,
                            contentDescription = "Glossario personale della serie",
                        )
                    }

                    // Action: Scrapbook Capture (Crop / Full Page / Quote)
                    IconButton(
                        onClick = { showScrapbookSheet = true },
                        enabled = uiState.engine != null,
                    ) {
                        Icon(
                            imageVector = GrimorioIcons.ContentCut,
                            contentDescription = "Salva nello Scrapbook",
                        )
                    }

                    // Action: "Imposta questa pagina come copertina"
                    IconButton(
                        onClick = onSetPageAsCover,
                        enabled = !uiState.isSettingCover && uiState.engine != null,
                    ) {
                        if (uiState.isSettingCover) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = GrimorioIcons.Image,
                                contentDescription = "Imposta questa pagina come copertina",
                            )
                        }
                    }

                    // Action: Toggle Bookmark
                    IconButton(onClick = onToggleBookmark) {
                        Icon(
                            imageVector = if (uiState.isCurrentPageBookmarked) {
                                GrimorioIcons.BookmarkFilled
                            } else {
                                GrimorioIcons.BookmarkOutline
                            },
                            tint = if (uiState.isCurrentPageBookmarked) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            contentDescription = if (uiState.isCurrentPageBookmarked) {
                                "Rimuovi segnalibro da pagina ${uiState.currentPage + 1}"
                            } else {
                                "Aggiungi segnalibro a pagina ${uiState.currentPage + 1}"
                            },
                        )
                    }
                }
            }
        }

        // Spring-Animated Bottom Bar HUD (Page Slider + Quick Settings)
        AnimatedVisibility(
            visible = uiState.isHudVisible && uiState.totalPages > 0,
            enter = if (reduceMotion) EnterTransition.None else slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) + fadeIn(),
            exit = if (reduceMotion) ExitTransition.None else slideOutVertically(
                targetOffsetY = { it },
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
            ) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                shape = RoundedCornerShape(28.dp),
                border = if (userPrefs.highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "${uiState.currentPage + 1}/${uiState.totalPages}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                        )

                        val isRtlSlider = uiState.readingDirection == ReadingDirection.RTL
                        CompositionLocalProvider(
                            LocalLayoutDirection provides if (isRtlSlider) LayoutDirection.Rtl else LayoutDirection.Ltr,
                        ) {
                            Slider(
                                value = uiState.currentPage.toFloat(),
                                onValueChange = { raw ->
                                    onPageChanged(raw.roundToInt())
                                },
                                valueRange = 0f..(uiState.totalPages - 1).coerceAtLeast(1).toFloat(),
                                enabled = uiState.totalPages > 1,
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics {
                                        contentDescription = "Avanzamento pagine"
                                        stateDescription = "Pagina ${uiState.currentPage + 1} di ${uiState.totalPages}"
                                    },
                            )
                        }

                        IconButton(onClick = { showSettingsSheet = true }) {
                            Icon(
                                imageVector = GrimorioIcons.Tune,
                                contentDescription = "Impostazioni lettura",
                            )
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (uiState.isHudVisible) 96.dp else 16.dp),
        )

        // Filtro lettura notturna: sopra a pagine e barre, caldo e scuro, non intercetta i tocchi.
        if (userPrefs.nightDimmerEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF1F0F00).copy(alpha = userPrefs.nightDimmerLevel * 0.85f)),
            )
        }
    }

    if (showSettingsSheet) {
        ReaderQuickSettingsSheet(
            readingDirection = uiState.readingDirection,
            scaleType = uiState.scaleType,
            autoCrop = uiState.autoCrop,
            keepScreenOn = uiState.keepScreenOn,
            isFolderLevelOverride = uiState.isFolderLevelOverride,
            userPrefs = userPrefs,
            onPrefsChange = onPrefsChange,
            pinnedReferences = uiState.pinnedReferences,
            currentPage = uiState.currentPage,
            onPinPage = { label -> showSettingsSheet = false; onPinPage(label) },
            onUnpinPage = onUnpinPage,
            onSetPageAsCover = {
                showSettingsSheet = false
                onSetPageAsCover()
            },
            onDismiss = { showSettingsSheet = false },
            onApply = { dir, scale, crop, screenOn, applyFolder ->
                onUpdateSettings(dir, scale, crop, screenOn, applyFolder)
            },
        )
    }

    val activeItem = uiState.item
    if (showGlossarySheet && activeItem != null) {
        SeriesGlossarySheet(
            seriesFolderPath = activeItem.folderPath,
            seriesDisplayName = activeItem.seriesName ?: activeItem.displayFolderName,
            onDismiss = { showGlossarySheet = false },
        )
    }

    val activeEngine = uiState.engine
    if (showScrapbookSheet && activeEngine != null) {
        ScrapbookCaptureSheet(
            documentKey = uiState.documentKey,
            pageIndex = uiState.currentPage,
            engine = activeEngine,
            isRtl = uiState.readingDirection == ReadingDirection.RTL,
            onSaveFullPage = onSaveScrapbookFullPage,
            onSaveCrop = onSaveScrapbookCrop,
            onSaveQuote = onSaveScrapbookQuote,
            onDismiss = { showScrapbookSheet = false },
        )
    }
}

@Composable
private fun VerticalWebtoonViewport(
    documentKey: String,
    engine: ReaderEngine,
    totalPages: Int,
    currentPage: Int,
    autoCrop: Boolean,
    volumeEvents: kotlinx.coroutines.flow.SharedFlow<VolumePageAction>,
    onPageChanged: (Int) -> Unit,
    onCenterTap: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = currentPage.coerceIn(0, totalPages - 1),
    )

    var webtoonScale by remember { mutableFloatStateOf(1f) }
    var webtoonPanX by remember { mutableFloatStateOf(0f) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (webtoonScale * zoomChange).coerceIn(1f, 3.5f)
        webtoonScale = nextScale
        webtoonPanX = if (nextScale <= 1.01f) 0f else webtoonPanX + panChange.x
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { index -> onPageChanged(index) }
    }

    LaunchedEffect(currentPage) {
        if (!listState.isScrollInProgress && listState.firstVisibleItemIndex != currentPage) {
            listState.scrollToItem(currentPage.coerceIn(0, totalPages - 1))
        }
    }

    LaunchedEffect(volumeEvents, totalPages) {
        volumeEvents.collect { action ->
            val target = when (action) {
                VolumePageAction.NEXT_PAGE -> (listState.firstVisibleItemIndex + 1).coerceAtMost(totalPages - 1)
                VolumePageAction.PREVIOUS_PAGE -> (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
            }
            if (reduceMotion) listState.scrollToItem(target) else listState.animateScrollToItem(target)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(totalPages) {
                detectTapGestures(
                    onDoubleTap = {
                        webtoonScale = if (webtoonScale > 1.1f) 1f else 2f
                        if (webtoonScale == 1f) webtoonPanX = 0f
                    },
                    onTap = { tap ->
                        when {
                            tap.x < size.width * 0.22f -> {
                                val prev = (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
                                coroutineScope.launch {
                                    if (reduceMotion) listState.scrollToItem(prev) else listState.animateScrollToItem(prev)
                                }
                            }
                            tap.x > size.width * 0.78f -> {
                                val next = (listState.firstVisibleItemIndex + 1).coerceAtMost(totalPages - 1)
                                coroutineScope.launch {
                                    if (reduceMotion) listState.scrollToItem(next) else listState.animateScrollToItem(next)
                                }
                            }
                            else -> onCenterTap()
                        }
                    },
                )
            }
            .transformable(state = transformState, canPan = { webtoonScale > 1.02f })
            .graphicsLayer {
                scaleX = webtoonScale
                scaleY = webtoonScale
                translationX = webtoonPanX
            },
    ) {
        items(
            count = totalPages,
            key = { index -> "webtoon_$index" },
        ) { pageIndex ->
            val dims by produceState(
                initialValue = PageDimensions(1000, 1414),
                key1 = documentKey,
                key2 = pageIndex,
            ) {
                runCatching { engine.getPageDimensions(pageIndex) }
                    .onSuccess { value = it }
            }

            val request = remember(documentKey, pageIndex, engine, autoCrop) {
                ReaderPageRequest(
                    documentKey = documentKey,
                    pageIndex = pageIndex,
                    engine = engine,
                    autoCrop = autoCrop,
                )
            }

            AsyncImage(
                model = request,
                contentDescription = "Pagina ${pageIndex + 1}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(dims.aspectRatio.coerceIn(0.15f, 4.0f)),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderQuickSettingsSheet(
    readingDirection: ReadingDirection,
    scaleType: ReaderScaleType,
    autoCrop: Boolean,
    keepScreenOn: Boolean,
    isFolderLevelOverride: Boolean,
    userPrefs: UserPreferences,
    onPrefsChange: ((UserPreferences) -> UserPreferences) -> Unit,
    pinnedReferences: List<PinnedReferenceEntity>,
    currentPage: Int,
    onPinPage: (String) -> Unit,
    onUnpinPage: (Int) -> Unit,
    onSetPageAsCover: () -> Unit,
    onDismiss: () -> Unit,
    onApply: (ReadingDirection, ReaderScaleType, Boolean, Boolean, Boolean) -> Unit,
) {
    var applyToFolder by remember(isFolderLevelOverride) { mutableStateOf(isFolderLevelOverride) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Impostazioni Lettura",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
            )

            // Explicit button for "Imposta questa pagina come copertina" also accessible here
            Surface(
                onClick = onSetPageAsCover,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = GrimorioIcons.Image,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        text = "Imposta questa pagina come copertina",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            Text(
                text = "Modalità di lettura",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val modes = listOf(
                    ReadingDirection.RTL to "RTL (Manga)",
                    ReadingDirection.LTR to "LTR (Comics/PDF)",
                    ReadingDirection.VERTICAL_WEBTOON to "Webtoon",
                )
                modes.forEach { (dir, label) ->
                    FilterChip(
                        selected = readingDirection == dir,
                        onClick = { onApply(dir, scaleType, autoCrop, keepScreenOn, applyToFolder) },
                        shape = CircleShape,
                        label = { Text(label) },
                    )
                }
            }

            if (readingDirection != ReadingDirection.VERTICAL_WEBTOON) {
                Text(
                    text = "Adattamento pagina",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val scales = listOf(
                        ReaderScaleType.FIT_PAGE to "Pagina intera",
                        ReaderScaleType.FIT_WIDTH to "Larghezza",
                        ReaderScaleType.FIT_HEIGHT to "Altezza",
                    )
                    scales.forEach { (st, label) ->
                        FilterChip(
                            selected = scaleType == st,
                            onClick = { onApply(readingDirection, st, autoCrop, keepScreenOn, applyToFolder) },
                            shape = CircleShape,
                            label = { Text(label) },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Ritaglio automatico margini (Auto-Crop)",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = "Rimuove i bordi bianchi o neri superflui dalle scansioni",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = autoCrop,
                    onCheckedChange = { checked ->
                        onApply(readingDirection, scaleType, checked, keepScreenOn, applyToFolder)
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Mantieni schermo sempre attivo",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Switch(
                    checked = keepScreenOn,
                    onCheckedChange = { checked ->
                        onApply(readingDirection, scaleType, autoCrop, checked, applyToFolder)
                    },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Applica a tutta la cartella / serie",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = "Salva questa configurazione come predefinita per i volumi della stessa cartella",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = applyToFolder,
                    onCheckedChange = { checked ->
                        applyToFolder = checked
                        onApply(readingDirection, scaleType, autoCrop, keepScreenOn, checked)
                    },
                )
            }

            NextGenReaderSection(
                userPrefs = userPrefs,
                onPrefsChange = onPrefsChange,
                pinnedReferences = pinnedReferences,
                currentPage = currentPage,
                onPinPage = onPinPage,
                onUnpinPage = onUnpinPage,
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private suspend fun PagerState.moveTo(page: Int, animated: Boolean) {
    if (animated) animateScrollToPage(page) else scrollToPage(page)
}

/** Desatura tutto il contenuto (pagine e barre) senza richiedere RenderEffect (API 31+). */
private fun Modifier.grayscale(enabled: Boolean): Modifier = if (!enabled) this else drawWithContent {
    val paint = Paint().apply {
        colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    }
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(0f, 0f, size.width, size.height), paint)
        drawContent()
        canvas.restore()
    }
}
