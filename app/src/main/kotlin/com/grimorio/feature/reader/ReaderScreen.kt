package com.grimorio.feature.reader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.compose.runtime.key
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.grimorio.app.ui.components.GrimorioCircleIconButton
import com.grimorio.app.ui.components.GrimorioOverlineLabel
import com.grimorio.app.ui.components.GrimorioPillBadge
import com.grimorio.app.ui.components.GrimorioTopBar
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.app.ui.theme.GrimorioShapes
import com.grimorio.app.ui.theme.GrimorioTheme
import com.grimorio.app.ui.theme.LocalReduceMotion
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.core.database.entity.PinnedReferenceEntity
import com.grimorio.core.model.BookFormat
import com.grimorio.core.model.ReaderOverrideTarget
import com.grimorio.core.model.ReaderScaleType
import com.grimorio.core.model.ReadingDirection
import com.grimorio.core.preferences.UserPreferences
import com.grimorio.engine.api.PageDimensions
import com.grimorio.engine.api.ReaderEngine
import com.grimorio.engine.api.coil.ReaderPageRequest
import com.grimorio.feature.glossary.SeriesGlossarySheet
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun ExternalReaderRoute(
    uriString: String,
    mimeType: String? = null,
    requestId: Long = 0L,
    onNavigateBack: () -> Unit,
) {
    val container = LocalAppContainer.current
    val appContext = LocalContext.current.applicationContext
    val viewModel: ReaderViewModel = viewModel(key = "external_reader_${uriString.hashCode()}_$requestId") {
        ReaderViewModel(
            appContext = appContext,
            libraryDao = container.libraryDao,
            readingProgressDao = container.readingProgressDao,
            settingsOverrideDao = container.readerSettingsOverrideDao,
            bookmarkDao = container.bookmarkDao,
            readingHistoryDao = container.readingHistoryDao,
            pinnedReferenceDao = container.pinnedReferenceDao,
            coverCacheManager = container.coverCacheManager,
            engineFactory = container.readerEngineFactory,
            volumeKeyController = container.volumeKeyController,
        )
    }
    LaunchedEffect(uriString, mimeType, requestId) {
        val parsed = runCatching { Uri.parse(uriString) }.getOrNull()
        if (parsed != null) {
            viewModel.openExternalDocument(uri = parsed, mimeType = mimeType)
        }
        viewModel.setHudVisibility(true)
    }

    ReaderRouteContent(
        viewModel = viewModel,
        onNavigateBack = onNavigateBack,
    )
}

@Composable
fun ReaderRoute(
    itemId: Long,
    initialPage: Int? = null,
    onNavigateBack: () -> Unit,
) {
    val container = LocalAppContainer.current
    val appContext = LocalContext.current.applicationContext
    val viewModel: ReaderViewModel = viewModel(key = "reader_$itemId") {
        ReaderViewModel(
            appContext = appContext,
            libraryDao = container.libraryDao,
            readingProgressDao = container.readingProgressDao,
            settingsOverrideDao = container.readerSettingsOverrideDao,
            bookmarkDao = container.bookmarkDao,
            readingHistoryDao = container.readingHistoryDao,
            pinnedReferenceDao = container.pinnedReferenceDao,
            coverCacheManager = container.coverCacheManager,
            engineFactory = container.readerEngineFactory,
            volumeKeyController = container.volumeKeyController,
        )
    }
    LaunchedEffect(itemId, initialPage) {
        viewModel.openDocument(itemId = itemId, initialPageOverride = initialPage)
        viewModel.setHudVisibility(true)
    }

    ReaderRouteContent(
        viewModel = viewModel,
        onNavigateBack = onNavigateBack,
    )
}

@Composable
private fun ReaderRouteContent(
    viewModel: ReaderViewModel,
    onNavigateBack: () -> Unit,
) {
    val container = LocalAppContainer.current
    val prefsScope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val globalOverride by container.readerSettingsOverrideDao
        .observeOverride("global")
        .collectAsStateWithLifecycle(initialValue = null)
    val activeDocItem = uiState.item
    val hasSpecificOverride by remember(activeDocItem?.id, activeDocItem?.folderPath, uiState.isExternalDocument) {
        if (activeDocItem == null || uiState.isExternalDocument || activeDocItem.id <= 0L) {
            flowOf(true)
        } else {
            container.readerSettingsOverrideDao.observeItemAndFolderOverrides(
                itemTargetId = ReaderOverrideTarget.forItem(activeDocItem.id),
                folderTargetId = ReaderOverrideTarget.forFolder(activeDocItem.folderPath),
            ).map { it.isNotEmpty() }
        }
    }.collectAsStateWithLifecycle(initialValue = true)

    val effectiveUiState = remember(uiState, globalOverride, hasSpecificOverride) {
        val g = globalOverride
        if (!hasSpecificOverride && g != null) {
            uiState.copy(
                readingDirection = g.readingDirection,
                scaleType = g.scaleType,
            )
        } else {
            uiState
        }
    }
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
        uiState = effectiveUiState,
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
    onPrefsChange: ((UserPreferences) -> UserPreferences) -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val userPrefs = LocalUserPreferences.current
    val ext = GrimorioTheme.extendedColors
    val snackbarHostState = remember { SnackbarHostState() }

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showIndexToolsSheet by remember { mutableStateOf(false) }
    var showGlossarySheet by remember { mutableStateOf(false) }

    val isEpub = uiState.item?.format == BookFormat.EPUB
    var isTextReflowMode by remember(uiState.item?.id, isEpub) {
        mutableStateOf(isEpub)
    }

    val paperTint = paperTintColor(userPrefs.paperTint, userPrefs.paperTintIntensity)

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onSnackbarShown()
    }

    val frameSpec = if (reduceMotion) snap<androidx.compose.ui.unit.Dp>() else spring(stiffness = Spring.StiffnessMedium)
    val frameHorizontalPadding by animateDpAsState(
        targetValue = if (uiState.isHudVisible) 20.dp else 0.dp,
        animationSpec = frameSpec,
        label = "reader_frame_h_pad",
    )
    val frameTopPadding by animateDpAsState(
        targetValue = if (uiState.isHudVisible) 118.dp else 0.dp,
        animationSpec = frameSpec,
        label = "reader_frame_top_pad",
    )
    val frameBottomPadding by animateDpAsState(
        targetValue = if (uiState.isHudVisible && uiState.totalPages > 0) 156.dp else 0.dp,
        animationSpec = frameSpec,
        label = "reader_frame_bottom_pad",
    )
    val frameCornerRadius by animateDpAsState(
        targetValue = if (uiState.isHudVisible) 24.dp else 0.dp,
        animationSpec = frameSpec,
        label = "reader_frame_corner",
    )

    val outerBg = if (uiState.isHudVisible) MaterialTheme.colorScheme.background else Color.Black
    val frameBg = if (uiState.isHudVisible) MaterialTheme.colorScheme.surfaceContainerLow else Color.Black

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(outerBg)
            .grayscale(userPrefs.readerGrayscale),
    ) {
        // Area Lettura Centrale: Cornice lavanda tenue arrotondata (che si espande a tutto schermo in modalità immersiva)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = frameHorizontalPadding,
                    end = frameHorizontalPadding,
                    top = frameTopPadding,
                    bottom = frameBottomPadding,
                )
                .clip(RoundedCornerShape(frameCornerRadius))
                .background(frameBg)
                .then(
                    if (uiState.isHudVisible && userPrefs.highContrast) {
                        Modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(frameCornerRadius))
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            when {
                uiState.isLoading -> {
                    CircularProgressIndicator(
                        color = if (uiState.isHudVisible) MaterialTheme.colorScheme.primary else Color.White,
                    )
                }
                uiState.errorMessage != null || uiState.engine == null -> {
                    val errTextColor = if (uiState.isHudVisible) MaterialTheme.colorScheme.onSurface else Color.White
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Icon(
                            imageVector = GrimorioIcons.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(48.dp),
                        )
                        Text(
                            text = uiState.errorMessage ?: "Errore apertura documento",
                            color = errTextColor,
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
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

                    key(uiState.documentKey) {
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

                            // Sync external jumps (Slider / Buttons / Volume keys) -> Pager
                            LaunchedEffect(uiState.currentPage) {
                                if (pagerState.currentPage != uiState.currentPage && !pagerState.isScrollInProgress) {
                                    if (reduceMotion) {
                                        pagerState.scrollToPage(uiState.currentPage)
                                    } else {
                                        pagerState.animateScrollToPage(uiState.currentPage)
                                    }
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
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(if (uiState.isHudVisible) 8.dp else 0.dp),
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
            }
        }

        // Quick Peek (pinned reference pages)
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

        // ───────────────────── 03 · Top Bar + Sub-bar Controlli Rapidi ─────────────────────
        AnimatedVisibility(
            visible = uiState.isHudVisible,
            enter = if (reduceMotion) EnterTransition.None else slideInVertically(
                initialOffsetY = { -it },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ) + fadeIn(),
            exit = if (reduceMotion) ExitTransition.None else slideOutVertically(
                targetOffsetY = { -it },
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
            ) + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    GrimorioTopBar(
                        title = uiState.item?.title ?: "Lettore",
                        onNavigateBack = onNavigateBack,
                        backContentDescription = "Chiudi lettore",
                        trailingContent = {
                            GrimorioCircleIconButton(
                                icon = GrimorioIcons.Settings,
                                contentDescription = "Impostazioni lettura",
                                onClick = { showSettingsSheet = true },
                            )
                        },
                    )

                    // Sub-bar controlli rapidi: Segmented pill "Testo" | "Tavole" + Badge formato
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ReaderModeSegmentedPill(
                            isTextSelected = isTextReflowMode,
                            onSelectText = {
                                isTextReflowMode = true
                                onUpdateSettings(
                                    uiState.readingDirection,
                                    ReaderScaleType.FIT_WIDTH,
                                    uiState.autoCrop,
                                    uiState.keepScreenOn,
                                    uiState.isFolderLevelOverride,
                                )
                            },
                            onSelectBoards = {
                                isTextReflowMode = false
                                onUpdateSettings(
                                    uiState.readingDirection,
                                    ReaderScaleType.FIT_PAGE,
                                    uiState.autoCrop,
                                    uiState.keepScreenOn,
                                    uiState.isFolderLevelOverride,
                                )
                            },
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (uiState.isCurrentPageBookmarked) {
                                Surface(
                                    onClick = onToggleBookmark,
                                    shape = CircleShape,
                                    color = ext.iconCircleContainer,
                                ) {
                                    Icon(
                                        imageVector = GrimorioIcons.BookmarkFilled,
                                        contentDescription = "Segnalibro attivo",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .padding(6.dp)
                                            .size(16.dp),
                                    )
                                }
                            }

                            GrimorioPillBadge(
                                text = uiState.item?.format?.name ?: "CBZ",
                                containerColor = ext.iconCircleContainer,
                                contentColor = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }

        // ───────────────────── 03 · Bottom Bar di Navigazione ─────────────────────
        AnimatedVisibility(
            visible = uiState.isHudVisible && uiState.totalPages > 0,
            enter = if (reduceMotion) EnterTransition.None else slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ) + fadeIn(),
            exit = if (reduceMotion) ExitTransition.None else slideOutVertically(
                targetOffsetY = { it },
                animationSpec = spring(stiffness = Spring.StiffnessMedium),
            ) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            val totalPages = uiState.totalPages.coerceAtLeast(1)
            val currentOneBased = (uiState.currentPage + 1).coerceIn(1, totalPages)
            val percent = ((currentOneBased.toFloat() / totalPages.toFloat()) * 100f)
                .roundToInt()
                .coerceIn(0, 100)
            val isOnLastPage = uiState.currentPage >= totalPages - 1

            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // 1. Slider / Progress bar lineare viola a tutta larghezza
                    val isRtlSlider = uiState.readingDirection == ReadingDirection.RTL
                    val maxPageFloat = (totalPages - 1).coerceAtLeast(1).toFloat()
                    val pageSliderState = remember(maxPageFloat) {
                        SliderState(
                            value = uiState.currentPage.toFloat().coerceIn(0f, maxPageFloat),
                            trackRange = 0f..maxPageFloat,
                        )
                    }
                    LaunchedEffect(uiState.currentPage, maxPageFloat) {
                        val target = uiState.currentPage.toFloat().coerceIn(0f, maxPageFloat)
                        if (kotlin.math.abs(pageSliderState.value - target) >= 0.5f) {
                            pageSliderState.value = target
                        }
                    }
                    CompositionLocalProvider(
                        LocalLayoutDirection provides if (isRtlSlider) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    ) {
                        Slider(
                            state = pageSliderState,
                            onValueChange = { raw ->
                                pageSliderState.value = raw
                                onPageChanged(raw.roundToInt())
                            },
                            enabled = totalPages > 1,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .semantics {
                                    contentDescription = "Avanzamento pagine"
                                    stateDescription = "Pagina $currentOneBased di $totalPages"
                                },
                        )
                    }

                    // 2. Sotto la barra: a sinistra "Pagina X di Y", a destra "X %"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Pagina $currentOneBased di $totalPages",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "$percent %",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    // 3. Riga pulsanti in basso: [≡]  [[ ]]  [<]  [   > Avanti   ]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Cerchio menu / indice (≡)
                        GrimorioCircleIconButton(
                            icon = GrimorioIcons.Menu,
                            contentDescription = "Indice e strumenti",
                            size = 44.dp,
                            onClick = { showIndexToolsSheet = true },
                        )

                        // Cerchio adattamento schermo ([ ])
                        GrimorioCircleIconButton(
                            icon = GrimorioIcons.FitScreen,
                            contentDescription = "Cambia adattamento pagina",
                            size = 44.dp,
                            onClick = {
                                val nextScale = when (uiState.scaleType) {
                                    ReaderScaleType.FIT_PAGE -> ReaderScaleType.FIT_WIDTH
                                    ReaderScaleType.FIT_WIDTH -> ReaderScaleType.FIT_HEIGHT
                                    ReaderScaleType.FIT_HEIGHT, ReaderScaleType.ORIGINAL -> ReaderScaleType.FIT_PAGE
                                }
                                onUpdateSettings(
                                    uiState.readingDirection,
                                    nextScale,
                                    uiState.autoCrop,
                                    uiState.keepScreenOn,
                                    uiState.isFolderLevelOverride,
                                )
                            },
                        )

                        // Cerchio pagina precedente (<)
                        GrimorioCircleIconButton(
                            icon = GrimorioIcons.ChevronLeft,
                            contentDescription = "Pagina precedente",
                            size = 44.dp,
                            enabled = uiState.currentPage > 0,
                            onClick = {
                                if (uiState.currentPage > 0) {
                                    onPageChanged(uiState.currentPage - 1)
                                }
                            },
                        )

                        // Pillola viola piena più larga a destra: > Avanti
                        Button(
                            onClick = {
                                if (!isOnLastPage) {
                                    onPageChanged(uiState.currentPage + 1)
                                }
                            },
                            enabled = !isOnLastPage,
                            shape = GrimorioShapes.Pill,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                        ) {
                            Icon(
                                imageVector = GrimorioIcons.ChevronRight,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Avanti",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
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
                .padding(bottom = if (uiState.isHudVisible) 160.dp else 16.dp),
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

    if (showIndexToolsSheet) {
        ReaderIndexAndToolsSheet(
            currentPage = uiState.currentPage,
            totalPages = uiState.totalPages,
            bookmarkedPages = uiState.bookmarkedPages,
            isCurrentPageBookmarked = uiState.isCurrentPageBookmarked,
            isSettingCover = uiState.isSettingCover,
            hasItem = uiState.item != null && !uiState.isExternalDocument,
            hasEngine = uiState.engine != null && !uiState.isExternalDocument,
            onJumpToPage = { pageIdx ->
                showIndexToolsSheet = false
                onPageChanged(pageIdx)
            },
            onToggleBookmark = onToggleBookmark,
            onOpenGlossary = {
                showIndexToolsSheet = false
                showGlossarySheet = true
            },
            onSetPageAsCover = {
                showIndexToolsSheet = false
                onSetPageAsCover()
            },
            onDismiss = { showIndexToolsSheet = false },
        )
    }

    if (showSettingsSheet) {
        ReaderQuickSettingsSheet(
            readingDirection = uiState.readingDirection,
            scaleType = uiState.scaleType,
            autoCrop = uiState.autoCrop,
            keepScreenOn = uiState.keepScreenOn,
            isFolderLevelOverride = uiState.isFolderLevelOverride,
            isExternalDocument = uiState.isExternalDocument,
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
    if (showGlossarySheet && activeItem != null && !uiState.isExternalDocument) {
        SeriesGlossarySheet(
            seriesFolderPath = activeItem.folderPath,
            seriesDisplayName = activeItem.seriesName ?: activeItem.displayFolderName,
            onDismiss = { showGlossarySheet = false },
        )
    }
}

@Composable
private fun ReaderModeSegmentedPill(
    isTextSelected: Boolean,
    onSelectText: () -> Unit,
    onSelectBoards: () -> Unit,
) {
    val ext = GrimorioTheme.extendedColors
    val highContrast = LocalUserPreferences.current.highContrast

    Surface(
        shape = GrimorioShapes.Pill,
        color = ext.topBarCircleContainer,
        border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SegmentedPillOption(
                label = "Testo",
                selected = isTextSelected,
                onClick = onSelectText,
            )
            SegmentedPillOption(
                label = "Tavole",
                selected = !isTextSelected,
                onClick = onSelectBoards,
            )
        }
    }
}

@Composable
private fun SegmentedPillOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = GrimorioShapes.Pill,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ReaderIndexAndToolsSheet(
    currentPage: Int,
    totalPages: Int,
    bookmarkedPages: Set<Int>,
    isCurrentPageBookmarked: Boolean,
    isSettingCover: Boolean,
    hasItem: Boolean,
    hasEngine: Boolean,
    onJumpToPage: (Int) -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenGlossary: () -> Unit,
    onSetPageAsCover: () -> Unit,
    onDismiss: () -> Unit,
) {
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
                text = "Indice e strumenti",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
            )

            // Quick Actions (library items only)
            if (hasItem) {
                ReaderToolActionCard(
                    icon = if (isCurrentPageBookmarked) GrimorioIcons.BookmarkFilled else GrimorioIcons.BookmarkOutline,
                    title = if (isCurrentPageBookmarked) {
                        "Rimuovi segnalibro da pagina ${currentPage + 1}"
                    } else {
                        "Aggiungi segnalibro a pagina ${currentPage + 1}"
                    },
                    subtitle = "Salva questa pagina per ritrovarla subito",
                    onClick = onToggleBookmark,
                )
            }

            if (hasEngine) {
                ReaderToolActionCard(
                    icon = GrimorioIcons.Image,
                    title = "Imposta questa pagina come copertina",
                    subtitle = if (isSettingCover) "Salvataggio copertina in corso…" else "Usa la pagina ${currentPage + 1} come copertina del volume",
                    onClick = onSetPageAsCover,
                )
            }

            if (hasItem) {
                ReaderToolActionCard(
                    icon = GrimorioIcons.Notes,
                    title = "Glossario personale della serie",
                    subtitle = "Consulta o aggiungi note su personaggi e luoghi",
                    onClick = onOpenGlossary,
                )
            }

            // Bookmarked Pages Jump List
            if (bookmarkedPages.isNotEmpty()) {
                HorizontalDivider()
                GrimorioOverlineLabel(text = "SEGNALIBRI SALVATI (${bookmarkedPages.size})")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    bookmarkedPages.sorted().forEach { pageIdx ->
                        Surface(
                            onClick = { onJumpToPage(pageIdx) },
                            shape = CircleShape,
                            color = if (pageIdx == currentPage) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            contentColor = if (pageIdx == currentPage) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        ) {
                            Text(
                                text = "Pag. ${pageIdx + 1}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            // Quick Milestone Jumps (Inizio / 25% / 50% / 75% / Fine)
            if (totalPages > 4) {
                HorizontalDivider()
                GrimorioOverlineLabel(text = "SALTO RAPIDO")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val milestones = listOf(
                        "Inizio" to 0,
                        "25%" to (totalPages * 0.25f).roundToInt().coerceIn(0, totalPages - 1),
                        "50%" to (totalPages * 0.50f).roundToInt().coerceIn(0, totalPages - 1),
                        "Fine" to (totalPages - 1),
                    )
                    milestones.forEach { (label, targetIdx) ->
                        Surface(
                            onClick = { onJumpToPage(targetIdx) },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 10.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ReaderToolActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val ext = GrimorioTheme.extendedColors
    Surface(
        onClick = onClick,
        shape = GrimorioShapes.ListCard,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(ext.iconCircleContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = GrimorioIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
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
    val transformState = rememberTransformableState { _, zoomChange, panChange, _ ->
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
    isExternalDocument: Boolean = false,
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Impostazioni Lettura",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
            )

            if (!isExternalDocument) {
                Surface(
                    onClick = onSetPageAsCover,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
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
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Imposta questa pagina come copertina",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Text(
                text = "Direzione delle tavole",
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
                        ReaderScaleType.FIT_PAGE to "Adatta allo schermo",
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

            if (!isExternalDocument) {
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
