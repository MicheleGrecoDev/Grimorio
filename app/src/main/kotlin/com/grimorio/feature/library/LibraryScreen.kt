package com.grimorio.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.grimorio.app.R
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.app.ui.components.GrimorioOverlineLabel
import com.grimorio.app.ui.components.GrimorioPillBadge
import com.grimorio.app.ui.components.GrimorioSectionHeader
import com.grimorio.app.ui.components.GrimorioSeriesCard
import com.grimorio.app.ui.components.GrimorioTopBar
import com.grimorio.app.ui.components.formatSeriesRangeAndFormats
import com.grimorio.app.ui.components.formatTwoDigitVolume
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.app.ui.theme.GrimorioShapes
import com.grimorio.app.ui.theme.GrimorioTheme
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.app.ui.theme.rememberBoundsTransform
import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.CategoryFilter
import com.grimorio.core.model.LibraryFolderGroup
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.LibrarySortOption
import com.grimorio.core.model.LibraryViewMode
import com.grimorio.core.model.ReadingStatus
import com.grimorio.core.model.util.NaturalSortComparator
import com.grimorio.feature.settings.SettingsViewModel
import com.grimorio.feature.settings.UpdateReleaseBottomSheet
import com.grimorio.feature.settings.UpdaterUiState
import java.io.File

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun LibraryRoute(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onOpenDetails: (itemId: Long, origin: String) -> Unit,
    onOpenReaderDirect: (itemId: Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenOrders: () -> Unit,
    onOpenCollections: (Int) -> Unit = {},
    onOpenWifiDrop: () -> Unit = {},
    onOpenProtectedShelf: () -> Unit,
) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val extras = rememberHomeExtras()

    val viewModel: LibraryViewModel = viewModel {
        LibraryViewModel(
            libraryDao = container.libraryDao,
            preferencesRepository = container.preferencesRepository,
            syncScheduler = container.syncScheduler,
            coverCacheManager = container.coverCacheManager,
        )
    }
    val updaterViewModel: SettingsViewModel = viewModel(key = "home_updater_vm") {
        SettingsViewModel(
            repository = container.userPreferencesRepository,
            libraryPreferencesRepository = container.preferencesRepository,
            updaterRepository = container.gitHubUpdaterRepository,
            localBackupManager = container.localBackupManager,
            syncScheduler = container.syncScheduler,
        )
    }

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val updaterState by updaterViewModel.updaterState.collectAsStateWithLifecycle()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                updaterViewModel.retryInstallIfPermitted(
                    onLaunchIntent = { intent -> runCatching { context.startActivity(intent) } },
                    autoOnly = true,
                )
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = uiState.selectedFolderPath != null) {
        viewModel.closeSelectedFolder()
    }

    LibraryScreen(
        uiState = uiState,
        updaterState = updaterState,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        onOpenDetails = onOpenDetails,
        onOpenReaderDirect = onOpenReaderDirect,
        onViewModeChange = viewModel::setViewMode,
        onOpenFolder = viewModel::openFolder,
        onCloseFolder = viewModel::closeSelectedFolder,
        onCategoryFilterChange = viewModel::setCategoryFilter,
        onSortOptionChange = viewModel::setSortOption,
        onToggleSearch = viewModel::toggleSearch,
        onSearchQueryChange = viewModel::updateSearchQuery,
        onRescanClick = viewModel::triggerManualRescan,
        onCheckUpdatesClick = updaterViewModel::checkForUpdates,
        onUpdaterSnackbarShown = updaterViewModel::consumeSnackbar,
        onOpenSettings = onOpenSettings,
        onOpenHistory = onOpenHistory,
        onOpenOrders = onOpenOrders,
        onOpenCollections = onOpenCollections,
        onOpenWifiDrop = onOpenWifiDrop,
        onOpenProtectedShelf = onOpenProtectedShelf,
        onOpenSurprise = extras::openSurprise,
        onTitleLongPress = onOpenProtectedShelf,
        topExtras = { SmartShelvesBar(extras, onOpenDetails) },
    )

    val pendingUpdate = updaterState.availableUpdate
    if (pendingUpdate != null) {
        UpdateReleaseBottomSheet(
            update = pendingUpdate,
            downloadState = updaterState.downloadState,
            onStartDownload = {
                updaterViewModel.startDownload { intent -> runCatching { context.startActivity(intent) } }
            },
            onCancelDownload = updaterViewModel::cancelDownload,
            onAuthorizeOrInstall = {
                updaterViewModel.retryInstallIfPermitted(
                    onLaunchIntent = { intent -> runCatching { context.startActivity(intent) } },
                    autoOnly = false,
                )
            },
            onDismiss = updaterViewModel::dismissUpdateSheet,
        )
    }

    SurpriseHost(extras, onStartReading = onOpenReaderDirect)
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalSharedTransitionApi::class,
)
@Composable
fun LibraryScreen(
    uiState: LibraryUiState,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onOpenDetails: (itemId: Long, origin: String) -> Unit,
    onOpenReaderDirect: (itemId: Long) -> Unit,
    onViewModeChange: (LibraryViewMode) -> Unit,
    onOpenFolder: (String) -> Unit,
    onCloseFolder: () -> Unit,
    onCategoryFilterChange: (CategoryFilter) -> Unit,
    onSortOptionChange: (LibrarySortOption) -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onRescanClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    updaterState: UpdaterUiState = UpdaterUiState(),
    onCheckUpdatesClick: () -> Unit = {},
    onUpdaterSnackbarShown: () -> Unit = {},
    onOpenOrders: () -> Unit = {},
    onOpenCollections: (Int) -> Unit = {},
    onOpenWifiDrop: () -> Unit = {},
    onOpenProtectedShelf: () -> Unit = {},
    onOpenSurprise: () -> Unit = {},
    onTitleLongPress: () -> Unit = {},
    topExtras: @Composable () -> Unit = {},
    extraActions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showSortSheet by remember { mutableStateOf(false) }
    var showSmartShelves by rememberSaveable { mutableStateOf(false) }
    var activeSeriesCategoryName by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(updaterState.snackbarMessage) {
        val msg = updaterState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onUpdaterSnackbarShown()
    }

    val selectedFolderPath = uiState.selectedFolderPath
    if (selectedFolderPath != null) {
        val group = remember(uiState.folderGroups, selectedFolderPath) {
            uiState.folderGroups.firstOrNull { it.folderPath == selectedFolderPath }
        }
        val effectiveCategory = remember(activeSeriesCategoryName, group) {
            activeSeriesCategoryName
                ?.let { name -> BookCategory.entries.firstOrNull { it.name == name } }
                ?: group?.dominantCategory
                ?: BookCategory.COMIC
        }

        SeriesFolderDetailScreen(
            folderPath = selectedFolderPath,
            folderGroup = group,
            fallbackItems = uiState.visibleItems,
            sectionCategory = effectiveCategory,
            onNavigateBack = {
                activeSeriesCategoryName = null
                onCloseFolder()
            },
            onOpenDetails = { itemId -> onOpenDetails(itemId, "grid") },
        )
        return
    }

    // ───────────────────────────── 01 · HOME (Grimorio / Home) ─────────────────────────────

    val singleBooks = remember(uiState.visibleItems) {
        uiState.visibleItems.filter { it.category == BookCategory.BOOK }
    }

    val comicSeriesGroups = remember(uiState.folderGroups) {
        uiState.folderGroups.mapNotNull { group ->
            val comicItems = group.items.filter { it.category == BookCategory.COMIC }
            when {
                group.dominantCategory == BookCategory.COMIC -> group
                comicItems.isNotEmpty() -> group.copy(
                    itemCount = comicItems.size,
                    items = comicItems,
                    dominantCategory = BookCategory.COMIC,
                )
                else -> null
            }
        }
    }

    val mangaSeriesGroups = remember(uiState.folderGroups) {
        uiState.folderGroups.mapNotNull { group ->
            val mangaItems = group.items.filter { it.category == BookCategory.MANGA }
            when {
                group.dominantCategory == BookCategory.MANGA -> group
                mangaItems.isNotEmpty() -> group.copy(
                    itemCount = mangaItems.size,
                    items = mangaItems,
                    dominantCategory = BookCategory.MANGA,
                )
                else -> null
            }
        }
    }

    val heroItems = remember(uiState.continueReading, uiState.visibleItems) {
        if (uiState.continueReading.isNotEmpty()) {
            uiState.continueReading
        } else {
            uiState.visibleItems.take(1)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            HomeTopBar(
                isCheckingUpdate = updaterState.isChecking,
                isScanning = uiState.syncStatus.isScanning,
                scanProcessed = uiState.syncStatus.processedCount,
                scanTotal = uiState.syncStatus.totalCount,
                scanFileName = uiState.syncStatus.currentFileName,
                isSearchActive = uiState.isSearchActive,
                searchQuery = uiState.searchQuery,
                onCheckUpdatesClick = onCheckUpdatesClick,
                onTitleLongPress = onTitleLongPress,
                onSearchQueryChange = onSearchQueryChange,
                onCloseSearch = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        onSearchQueryChange("")
                    } else {
                        onToggleSearch()
                    }
                },
            )
        },
        bottomBar = {
            GrimorioHomeBottomBar(
                onOpenSettings = onOpenSettings,
            )
        },
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = uiState.syncStatus.isScanning,
            onRefresh = onRescanClick,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 8.dp,
                    bottom = 28.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // Quick Pill Strip preserving all Grimorio features harmoniously
                item(key = "home_quick_pills") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HomeQuickFeaturesRow(
                            isSearchActive = uiState.isSearchActive,
                            isSmartShelvesOpen = showSmartShelves,
                            onToggleSearch = onToggleSearch,
                            onOpenSurprise = onOpenSurprise,
                            onToggleSmartShelves = { showSmartShelves = !showSmartShelves },
                            onOpenHistory = onOpenHistory,
                            onOpenCollections = onOpenCollections,
                            onOpenOrders = onOpenOrders,
                            onOpenWifiDrop = onOpenWifiDrop,
                            onOpenProtectedShelf = onOpenProtectedShelf,
                            onOpenSort = { showSortSheet = true },
                            onRescanClick = onRescanClick,
                        )

                        AnimatedVisibility(
                            visible = showSmartShelves,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            topExtras()
                        }
                    }
                }

                if (uiState.totalLibraryCount == 0 && uiState.visibleItems.isEmpty()) {
                    item(key = "empty_library") {
                        EmptyLibraryPlaceholder(isScanning = uiState.syncStatus.isScanning)
                    }
                } else {
                    // 01.A — Hero Card "In lettura"
                    if (heroItems.isNotEmpty() && !uiState.isSearchActive) {
                        item(key = "hero_continue_reading") {
                            InReadingHeroSection(
                                items = heroItems,
                                isActualReading = uiState.continueReading.isNotEmpty(),
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope,
                                onCardClick = { item -> onOpenDetails(item.id, "carousel") },
                                onResumeClick = { item -> onOpenReaderDirect(item.id) },
                            )
                        }
                    }

                    // Active Search Direct Volume Matches
                    if (uiState.isSearchActive && uiState.searchQuery.isNotBlank()) {
                        item(key = "search_direct_header") {
                            GrimorioSectionHeader(
                                title = "Risultati ricerca",
                                subtitle = "${uiState.visibleItems.size} volumi",
                            )
                        }
                        if (uiState.visibleItems.isEmpty()) {
                            item(key = "search_empty") {
                                SectionEmptyHintCard("Nessun volume corrisponde a \"${uiState.searchQuery}\".")
                            }
                        } else {
                            item(key = "search_results_row") {
                                BooksHorizontalRow(
                                    books = uiState.visibleItems,
                                    sharedTransitionScope = sharedTransitionScope,
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    onBookClick = { item -> onOpenDetails(item.id, "grid") },
                                )
                            }
                        }
                    }

                    // 01.B — Sezione 1: "I miei libri" ("File singoli")
                    item(key = "section_books") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            GrimorioSectionHeader(
                                title = "I miei libri",
                                subtitle = "File singoli",
                            )
                            if (singleBooks.isEmpty()) {
                                SectionEmptyHintCard("Nessun libro singolo (EPUB / PDF) trovato nella cartella.")
                            } else {
                                BooksHorizontalRow(
                                    books = singleBooks,
                                    sharedTransitionScope = sharedTransitionScope,
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    onBookClick = { item -> onOpenDetails(item.id, "grid") },
                                )
                            }
                        }
                    }

                    // 01.C — Sezione 2: "I miei comics" ("Cartelle di serie")
                    item(key = "section_comics_header") {
                        GrimorioSectionHeader(
                            title = "I miei comics",
                            subtitle = "Cartelle di serie",
                        )
                    }
                    if (comicSeriesGroups.isEmpty()) {
                        item(key = "section_comics_empty") {
                            SectionEmptyHintCard(
                                text = "Nessuna serie comics presente nella libreria.",
                                containerColor = GrimorioTheme.extendedColors.comicsContainer,
                            )
                        }
                    } else {
                        items(
                            items = comicSeriesGroups,
                            key = { "comic_series_${it.folderPath}" },
                        ) { group ->
                            GrimorioSeriesCard(
                                title = group.displayName,
                                subtitle = formatSeriesRangeAndFormats(group.items),
                                isComicsAccent = true,
                                onClick = {
                                    activeSeriesCategoryName = BookCategory.COMIC.name
                                    onOpenFolder(group.folderPath)
                                },
                            )
                        }
                    }

                    // 01.D — Sezione 3: "I miei manga" ("Solo serie")
                    item(key = "section_manga_header") {
                        GrimorioSectionHeader(
                            title = "I miei manga",
                            subtitle = "Solo serie",
                        )
                    }
                    if (mangaSeriesGroups.isEmpty()) {
                        item(key = "section_manga_empty") {
                            SectionEmptyHintCard("Nessuna serie manga presente nella libreria.")
                        }
                    } else {
                        items(
                            items = mangaSeriesGroups,
                            key = { "manga_series_${it.folderPath}" },
                        ) { group ->
                            GrimorioSeriesCard(
                                title = group.displayName,
                                subtitle = formatSeriesRangeAndFormats(group.items),
                                isComicsAccent = false,
                                onClick = {
                                    activeSeriesCategoryName = BookCategory.MANGA.name
                                    onOpenFolder(group.folderPath)
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSortSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSortSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp),
            ) {
                Text(
                    text = "Ordina libreria per",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )

                val options = listOf(
                    LibrarySortOption.TITLE_ASC to "Titolo (A - Z, Natural Sort)",
                    LibrarySortOption.RECENTLY_READ to "Letti di recente",
                    LibrarySortOption.VOLUME_ASC to "Serie e Numero Volume",
                    LibrarySortOption.RECENTLY_MODIFIED to "Data modifica file",
                    LibrarySortOption.FILE_SIZE_DESC to "Dimensione file",
                )

                options.forEach { (option, label) ->
                    ListItem(
                        headlineContent = { Text(label) },
                        leadingContent = {
                            RadioButton(
                                selected = uiState.sortOption == option,
                                onClick = null,
                            )
                        },
                        modifier = Modifier.clickable {
                            onSortOptionChange(option)
                            showSortSheet = false
                        },
                    )
                }
            }
        }
    }
}

// ───────────────────────────── Top Bar & Bottom Bar (01 · Home) ─────────────────────────────

@Composable
private fun HomeTopBar(
    isCheckingUpdate: Boolean,
    isScanning: Boolean,
    scanProcessed: Int,
    scanTotal: Int,
    scanFileName: String?,
    isSearchActive: Boolean,
    searchQuery: String,
    onCheckUpdatesClick: () -> Unit,
    onTitleLongPress: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
) {
    val ext = GrimorioTheme.extendedColors
    val highContrast = LocalUserPreferences.current.highContrast

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 10.dp, bottom = 6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Sinistra: Pillola lavanda tenue con logo Grimorio
                Surface(
                    shape = GrimorioShapes.Pill,
                    color = ext.topBarCircleContainer,
                    border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
                    modifier = Modifier
                        .clip(GrimorioShapes.Pill)
                        .combinedClickable(
                            onClick = {},
                            onLongClick = onTitleLongPress,
                        ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_grimorio_logo),
                            contentDescription = "Logo Grimorio",
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = "GRIMORIO",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.1.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                // Destra: Pulsante pillola viola pieno con icona refresh e testo "Aggiorna app"
                Button(
                    onClick = onCheckUpdatesClick,
                    enabled = !isCheckingUpdate,
                    shape = GrimorioShapes.Pill,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    if (isCheckingUpdate) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = GrimorioIcons.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Aggiorna app",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Live SAF Differential Scan Banner
            AnimatedVisibility(
                visible = isScanning,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                ) {
                    val label = if (scanTotal > 0) {
                        "Scansione in corso ($scanProcessed/$scanTotal): ${scanFileName.orEmpty()}"
                    } else {
                        "Scansione rapida cartella SAF in corso…"
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    if (scanTotal > 0) {
                        LinearProgressIndicator(
                            progress = { (scanProcessed.toFloat() / scanTotal.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(CircleShape),
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(CircleShape),
                        )
                    }
                }
            }

            // Inline Search Pill Bar
            AnimatedVisibility(
                visible = isSearchActive,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    singleLine = true,
                    shape = GrimorioShapes.Pill,
                    placeholder = { Text("Cerca titolo, serie o autore…") },
                    leadingIcon = {
                        Icon(GrimorioIcons.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        IconButton(onClick = onCloseSearch) {
                            Icon(GrimorioIcons.Close, contentDescription = "Chiudi ricerca")
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedBorderColor = Color.Transparent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun GrimorioHomeBottomBar(
    onOpenSettings: () -> Unit,
) {
    Column {
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        )
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
        ) {
            NavigationBarItem(
                selected = true,
                onClick = {},
                icon = {
                    Icon(
                        imageVector = GrimorioIcons.AutoStories,
                        contentDescription = "Home",
                    )
                },
                label = {
                    Text(
                        text = "Home",
                        fontWeight = FontWeight.Bold,
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.surfaceContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )

            NavigationBarItem(
                selected = false,
                onClick = onOpenSettings,
                icon = {
                    Icon(
                        imageVector = GrimorioIcons.Settings,
                        contentDescription = "Impostazioni",
                    )
                },
                label = {
                    Text(
                        text = "Impostazioni",
                        fontWeight = FontWeight.Medium,
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.surfaceContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

@Composable
private fun HomeQuickFeaturesRow(
    isSearchActive: Boolean,
    isSmartShelvesOpen: Boolean,
    onToggleSearch: () -> Unit,
    onOpenSurprise: () -> Unit,
    onToggleSmartShelves: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenCollections: (Int) -> Unit,
    onOpenOrders: () -> Unit,
    onOpenWifiDrop: () -> Unit,
    onOpenProtectedShelf: () -> Unit,
    onOpenSort: () -> Unit,
    onRescanClick: () -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            QuickActionPill(
                icon = GrimorioIcons.Search,
                label = "Cerca",
                active = isSearchActive,
                onClick = onToggleSearch,
            )
        }
        item {
            QuickActionPill(
                icon = GrimorioIcons.History,
                label = "Cronologia",
                onClick = onOpenHistory,
            )
        }
        item {
            QuickActionPill(
                icon = GrimorioIcons.Casino,
                label = "Sorprendimi",
                onClick = onOpenSurprise,
            )
        }
        item {
            QuickActionPill(
                icon = GrimorioIcons.AutoStories,
                label = "Scaffali",
                active = isSmartShelvesOpen,
                onClick = onToggleSmartShelves,
            )
        }
        item {
            QuickActionPill(
                icon = GrimorioIcons.ContentCut,
                label = "Scrapbook",
                onClick = { onOpenCollections(0) },
            )
        }
        item {
            QuickActionPill(
                icon = GrimorioIcons.BarChart,
                label = "Statistiche",
                onClick = { onOpenCollections(1) },
            )
        }
        item {
            QuickActionPill(
                icon = GrimorioIcons.BookmarkOutline,
                label = "Ordini",
                onClick = onOpenOrders,
            )
        }
        item {
            QuickActionPill(
                icon = GrimorioIcons.Wifi,
                label = "Wi-Fi Drop",
                onClick = onOpenWifiDrop,
            )
        }
        item {
            QuickActionPill(
                icon = GrimorioIcons.Sort,
                label = "Ordina",
                onClick = onOpenSort,
            )
        }
        item {
            QuickActionPill(
                icon = GrimorioIcons.Refresh,
                label = "Scansiona",
                onClick = onRescanClick,
            )
        }
        item {
            QuickActionPill(
                icon = GrimorioIcons.Lock,
                label = "Protetto",
                onClick = onOpenProtectedShelf,
            )
        }
    }
}

@Composable
private fun QuickActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    active: Boolean = false,
) {
    val highContrast = LocalUserPreferences.current.highContrast
    val bg = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow
    val fg = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface

    Surface(
        onClick = onClick,
        shape = GrimorioShapes.Pill,
        color = bg,
        contentColor = fg,
        border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = if (active) fg else MaterialTheme.colorScheme.primary,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

// ───────────────────────────── Hero Card "In lettura" ─────────────────────────────

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun InReadingHeroSection(
    items: List<LibraryItem>,
    isActualReading: Boolean,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onCardClick: (LibraryItem) -> Unit,
    onResumeClick: (LibraryItem) -> Unit,
) {
    if (items.size == 1) {
        InReadingHeroCard(
            item = items.first(),
            isActualReading = isActualReading,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
            onCardClick = { onCardClick(items.first()) },
            onResumeClick = { onResumeClick(items.first()) },
        )
    } else {
        val pagerState = rememberPagerState(pageCount = { items.size })
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HorizontalPager(
                state = pagerState,
                pageSpacing = 12.dp,
            ) { index ->
                val item = items[index]
                InReadingHeroCard(
                    item = item,
                    isActualReading = isActualReading,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    onCardClick = { onCardClick(item) },
                    onResumeClick = { onResumeClick(item) },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(items.size.coerceAtMost(8)) { idx ->
                    val selected = pagerState.currentPage == idx
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .size(width = if (selected) 16.dp else 6.dp, height = 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHighest,
                            ),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun InReadingHeroCard(
    item: LibraryItem,
    isActualReading: Boolean,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onCardClick: () -> Unit,
    onResumeClick: () -> Unit,
) {
    val ext = GrimorioTheme.extendedColors
    val highContrast = LocalUserPreferences.current.highContrast

    Card(
        onClick = onCardClick,
        shape = GrimorioShapes.HeroCard,
        border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
        colors = CardDefaults.cardColors(
            containerColor = ext.heroContainer,
            contentColor = ext.onHeroContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GrimorioOverlineLabel(
                    text = "IN LETTURA",
                    color = ext.onHeroContainer.copy(alpha = 0.72f),
                )

                Text(
                    text = item.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = ext.onHeroContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                item.progress?.takeIf { it.totalPages > 0 }?.let { prog ->
                    Text(
                        text = "Pagina ${prog.currentPage + 1} di ${prog.totalPages} · ${(item.progressPercent * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = ext.onHeroContainer.copy(alpha = 0.78f),
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Surface(
                    onClick = onResumeClick,
                    shape = GrimorioShapes.Pill,
                    color = ext.onHeroContainer.copy(alpha = 0.16f),
                    contentColor = ext.onHeroContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = if (isActualReading) "Riprendi →" else "Inizia →",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = ext.onHeroContainer,
                        )
                    }
                }
            }

            // Destra: Contenitore arrotondato con copertina reale o placeholder "COPERTINA" (#4A3480)
            with(sharedTransitionScope) {
                Box(
                    modifier = Modifier
                        .width(88.dp)
                        .aspectRatio(0.70f)
                        .clip(GrimorioShapes.CoverInner)
                        .background(ext.heroCoverContainer)
                        .sharedElement(
                            rememberSharedContentState(key = "cover_carousel_${item.id}"),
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
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(6.dp),
                        ) {
                            Icon(
                                imageVector = GrimorioIcons.AutoStories,
                                contentDescription = null,
                                tint = ext.onHeroContainer.copy(alpha = 0.85f),
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = "COPERTINA",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = ext.onHeroContainer.copy(alpha = 0.85f),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Sezione 1: "I miei libri" ─────────────────────────────

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun BooksHorizontalRow(
    books: List<LibraryItem>,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onBookClick: (LibraryItem) -> Unit,
) {
    val highContrast = LocalUserPreferences.current.highContrast

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(
            items = books,
            key = { "book_card_${it.id}" },
        ) { item ->
            Card(
                onClick = { onBookClick(item) },
                shape = RoundedCornerShape(22.dp),
                border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                modifier = Modifier.width(152.dp),
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.76f)
                            .clip(RoundedCornerShape(16.dp)),
                    ) {
                        with(sharedTransitionScope) {
                            BookCoverThumbnail(
                                coverPath = item.coverCachePath,
                                title = item.title,
                                contentDescription = item.talkBackDescription(),
                                hasError = item.hasError,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .sharedElement(
                                        rememberSharedContentState(key = "cover_grid_${item.id}"),
                                        animatedVisibilityScope = animatedVisibilityScope,
                                        boundsTransform = rememberBoundsTransform(),
                                    ),
                            )
                        }

                        // Badge pillola in alto a sinistra ("EPUB", "PDF", ecc.)
                        GrimorioPillBadge(
                            text = item.format.name,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.94f),
                            contentColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp),
                        )

                        if (item.readingStatus == ReadingStatus.COMPLETED) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp),
                            ) {
                                Icon(
                                    imageVector = GrimorioIcons.Check,
                                    contentDescription = "Completato",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier
                                        .padding(4.dp)
                                        .size(13.dp),
                                )
                            }
                        }

                        if (item.progressPercent > 0f && item.readingStatus != ReadingStatus.COMPLETED) {
                            LinearProgressIndicator(
                                progress = { item.progressPercent },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(4.dp),
                            )
                        }
                    }

                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        minLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionEmptyHintCard(
    text: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    val highContrast = LocalUserPreferences.current.highContrast
    Surface(
        shape = GrimorioShapes.ListCard,
        color = containerColor,
        border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
        )
    }
}

// ───────────────────── 05 & 06 · CARTELLE SERIE (Comics & Manga) ─────────────────────

@Composable
private fun SeriesFolderDetailScreen(
    folderPath: String,
    folderGroup: LibraryFolderGroup?,
    fallbackItems: List<LibraryItem>,
    sectionCategory: BookCategory,
    onNavigateBack: () -> Unit,
    onOpenDetails: (Long) -> Unit,
) {
    val ext = GrimorioTheme.extendedColors
    val highContrast = LocalUserPreferences.current.highContrast
    var ascendingOrder by rememberSaveable(folderPath) { mutableStateOf(true) }

    val isComics = sectionCategory == BookCategory.COMIC
    val topBarTitle = when (sectionCategory) {
        BookCategory.COMIC -> "I miei comics"
        BookCategory.MANGA -> "I miei manga"
        BookCategory.BOOK -> "I miei libri"
    }

    val seriesDisplayName = folderGroup?.displayName
        ?: folderPath.trim('/').substringAfterLast('/', folderPath.trim('/')).ifBlank { "Cartella Principale" }

    val rawVolumes = remember(folderGroup, fallbackItems, folderPath) {
        folderGroup?.items ?: fallbackItems.filter { it.folderPath == folderPath }
    }

    val sortedVolumes = remember(rawVolumes, ascendingOrder) {
        val base = rawVolumes.sortedWith { a, b ->
            val volCmp = compareValues(
                a.volumeNumber ?: Float.MAX_VALUE,
                b.volumeNumber ?: Float.MAX_VALUE,
            )
            if (volCmp != 0) volCmp else NaturalSortComparator.compare(a.title, b.title)
        }
        if (ascendingOrder) base else base.asReversed()
    }

    val bannerBg = if (isComics) ext.comicsContainer else ext.infoCardContainer

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            GrimorioTopBar(
                title = topBarTitle,
                onNavigateBack = onNavigateBack,
                backContentDescription = "Torna alla Home",
            )
        },
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 8.dp,
                bottom = 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Banner Serie (Header Card)
            item(key = "series_banner") {
                Card(
                    shape = GrimorioShapes.HeroCard,
                    border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
                    colors = CardDefaults.cardColors(containerColor = bannerBg),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = GrimorioIcons.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp),
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = seriesDisplayName,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val countLabel = if (sortedVolumes.size == 1) "1 volume" else "${sortedVolumes.size} volumi"
                            Text(
                                text = "Cartella · $countLabel",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Header Lista: "Volumi" a sinistra + chip pillola ordinamento "Numero ↑" a destra
            item(key = "volumes_list_header") {
                Spacer(modifier = Modifier.height(4.dp))
                GrimorioSectionHeader(
                    title = "Volumi",
                    trailingContent = {
                        Surface(
                            onClick = { ascendingOrder = !ascendingOrder },
                            shape = GrimorioShapes.Pill,
                            color = ext.topBarCircleContainer,
                            border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
                        ) {
                            Text(
                                text = if (ascendingOrder) "Numero ↑" else "Numero ↓",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                            )
                        }
                    },
                )
            }

            // Lista Volumi impilata
            itemsIndexed(
                items = sortedVolumes,
                key = { _, item -> "series_vol_${item.id}" },
            ) { index, item ->
                val naturalIndex = if (ascendingOrder) index + 1 else (sortedVolumes.size - index)
                val badgeNumber = formatTwoDigitVolume(item.volumeNumber, fallbackIndexOneBased = naturalIndex)
                val progressTag = when {
                    item.readingStatus == ReadingStatus.COMPLETED -> " · Completato"
                    item.progressPercent > 0f -> " · ${(item.progressPercent * 100).toInt()}%"
                    else -> ""
                }

                Card(
                    onClick = { onOpenDetails(item.id) },
                    shape = GrimorioShapes.ListCard,
                    border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        // Sinistra: Badge circolare/arrotondato lavanda con numero volume (01, 02, 03)
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(ext.iconCircleContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = badgeNumber,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = ext.onIconCircleContainer,
                                maxLines = 1,
                            )
                        }

                        // Centro: "TITOLO VOLUME" bold + sottotitolo "Vol. 01 · CBZ"
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Vol. $badgeNumber · ${item.format.name}$progressTag",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        // Destra: Chevron >
                        Icon(
                            imageVector = GrimorioIcons.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

// ───────────────────── Shared Thumbnail & Empty State (Preserved) ─────────────────────

@Composable
internal fun BookCoverThumbnail(
    coverPath: String?,
    title: String,
    contentDescription: String,
    hasError: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (!coverPath.isNullOrBlank()) {
            AsyncImage(
                model = File(coverPath),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(12.dp),
            ) {
                Icon(
                    imageVector = if (hasError) GrimorioIcons.ErrorOutline else GrimorioIcons.AutoStories,
                    contentDescription = null,
                    tint = if (hasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
                Text(
                    text = if (hasError) "File corrotto" else title,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryPlaceholder(isScanning: Boolean) {
    Card(
        shape = GrimorioShapes.HeroCard,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 48.dp, horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = GrimorioIcons.AutoStories,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = if (isScanning) "Indicizzazione dei tuoi libri…" else "Nessun volume trovato",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = if (isScanning) {
                    "I volumi appariranno qui automaticamente in tempo reale."
                } else {
                    "Aggiungi file EPUB, PDF, CBZ, CBR o ZIP nella cartella libreria scelta in Impostazioni."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
