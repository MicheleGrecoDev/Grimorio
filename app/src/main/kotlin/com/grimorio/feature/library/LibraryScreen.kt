package com.grimorio.feature.library

import com.grimorio.app.ui.icons.GrimorioIcons
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.app.ui.theme.rememberBoundsTransform
import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.CategoryFilter
import com.grimorio.core.model.LibraryFolderGroup
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.LibrarySortOption
import com.grimorio.core.model.LibraryViewMode
import com.grimorio.core.model.ReadingStatus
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
    val extras = rememberHomeExtras()
    val viewModel: LibraryViewModel = viewModel {
        LibraryViewModel(
            libraryDao = container.libraryDao,
            preferencesRepository = container.preferencesRepository,
            syncScheduler = container.syncScheduler,
            coverCacheManager = container.coverCacheManager,
        )
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = viewModel::onChangeLibraryFolder,
    )

    BackHandler(enabled = uiState.selectedFolderPath != null) {
        viewModel.closeSelectedFolder()
    }

    LibraryScreen(
        uiState = uiState,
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
        onPickAnotherFolderClick = { folderPickerLauncher.launch(null) },
        onOpenSettings = onOpenSettings,
        onOpenHistory = onOpenHistory,
        onTitleLongPress = onOpenProtectedShelf,
        topExtras = { SmartShelvesBar(extras, onOpenDetails) },
        extraActions = {
            HomeActions(
                vm = extras,
                onOpenOrders = onOpenOrders,
                onOpenCollections = onOpenCollections,
                onOpenWifiDrop = onOpenWifiDrop,
                onOpenProtectedShelf = onOpenProtectedShelf,
            )
        },
    )
    SurpriseHost(extras, onStartReading = onOpenReaderDirect)
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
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
    onPickAnotherFolderClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    onTitleLongPress: () -> Unit = {},
    topExtras: @Composable () -> Unit = {},
    extraActions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
) {
    var showSortSheet by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    val isToolbarExpanded by remember {
        derivedStateOf { !gridState.isScrollInProgress || gridState.firstVisibleItemIndex == 0 }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        if (uiState.viewMode == LibraryViewMode.FOLDERS && uiState.selectedFolderPath != null) {
                            val folderTitle = uiState.selectedFolderPath.trim('/')
                                .substringAfterLast('/', uiState.selectedFolderPath)
                                .ifBlank { "Cartella Principale" }
                            Text(
                                text = folderTitle,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            Text(
                                text = "Grimorio",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier.combinedClickable(onClick = {}, onLongClick = onTitleLongPress),
                            )
                        }
                    },
                    navigationIcon = {
                        if (uiState.viewMode == LibraryViewMode.FOLDERS && uiState.selectedFolderPath != null) {
                            IconButton(onClick = onCloseFolder) {
                                Icon(
                                    imageVector = GrimorioIcons.ArrowBack,
                                    contentDescription = "Torna alle cartelle",
                                )
                            }
                        }
                    },
                    actions = {
                        extraActions()
                        IconButton(onClick = onRescanClick) {
                            if (uiState.syncStatus.isScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = GrimorioIcons.Refresh,
                                    contentDescription = "Aggiorna libreria",
                                )
                            }
                        }
                        IconButton(onClick = onOpenHistory) {
                            Icon(
                                imageVector = GrimorioIcons.History,
                                contentDescription = "Cronologia",
                            )
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                imageVector = GrimorioIcons.Settings,
                                contentDescription = "Impostazioni",
                            )
                        }
                        IconButton(onClick = onPickAnotherFolderClick) {
                            Icon(
                                imageVector = GrimorioIcons.FolderOpen,
                                contentDescription = "Cambia cartella libreria",
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                )

                topExtras()

                // Background differential scan live banner
                AnimatedVisibility(
                    visible = uiState.syncStatus.isScanning,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        val total = uiState.syncStatus.totalCount
                        val processed = uiState.syncStatus.processedCount
                        val label = if (total > 0) {
                            "Scansione in corso ($processed/$total): ${uiState.syncStatus.currentFileName.orEmpty()}"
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
                        if (total > 0) {
                            LinearProgressIndicator(
                                progress = { (processed.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape),
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape),
                            )
                        }
                    }
                }

                // Inline Search Bar
                AnimatedVisibility(
                    visible = uiState.isSearchActive,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        shape = CircleShape,
                        placeholder = { Text("Cerca titolo, serie o autore…") },
                        leadingIcon = {
                            Icon(GrimorioIcons.Search, contentDescription = null)
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    if (uiState.searchQuery.isNotEmpty()) {
                                        onSearchQueryChange("")
                                    } else {
                                        onToggleSearch()
                                    }
                                },
                            ) {
                                Icon(GrimorioIcons.Close, contentDescription = "Chiudi ricerca")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 136.dp),
                state = gridState,
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = 112.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // 1. "Continua a leggere" Horizontal Carousel
                if (uiState.continueReading.isNotEmpty() && uiState.selectedFolderPath == null && !uiState.isSearchActive) {
                    item(
                        key = "header_continue_reading",
                        span = { GridItemSpan(maxLineSpan) },
                    ) {
                        ContinueReadingSection(
                            items = uiState.continueReading,
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            onCardClick = { item -> onOpenDetails(item.id, "carousel") },
                            onResumeClick = { item -> onOpenReaderDirect(item.id) },
                        )
                    }
                }

                // 2. Quick View Mode Switcher (Cartelle/Serie vs Tutti i File)
                item(
                    key = "header_view_mode_switcher",
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SingleChoiceSegmentedButtonRow {
                            SegmentedButton(
                                selected = uiState.viewMode == LibraryViewMode.ALL_FILES,
                                onClick = { onViewModeChange(LibraryViewMode.ALL_FILES) },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                icon = {
                                    Icon(
                                        imageVector = GrimorioIcons.GridView,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                label = { Text("Tutti", maxLines = 1, softWrap = false) },
                            )
                            SegmentedButton(
                                selected = uiState.viewMode == LibraryViewMode.FOLDERS,
                                onClick = { onViewModeChange(LibraryViewMode.FOLDERS) },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                icon = {
                                    Icon(
                                        imageVector = GrimorioIcons.Folder,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                label = { Text("Cartelle", maxLines = 1, softWrap = false) },
                            )
                        }

                        Text(
                            text = if (uiState.viewMode == LibraryViewMode.FOLDERS && uiState.selectedFolderPath == null) {
                                "${uiState.folderGroups.size} serie"
                            } else {
                                "${uiState.visibleItems.size} volumi"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // 3. Empty State or Content Grid
                val showingFolderCards = uiState.viewMode == LibraryViewMode.FOLDERS &&
                    uiState.selectedFolderPath == null

                if (showingFolderCards) {
                    if (uiState.folderGroups.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            EmptyLibraryPlaceholder(isScanning = uiState.syncStatus.isScanning)
                        }
                    } else {
                        items(
                            items = uiState.folderGroups,
                            key = { "folder_${it.folderPath}" },
                        ) { group ->
                            FolderGroupCard(
                                group = group,
                                onClick = { onOpenFolder(group.folderPath) },
                            )
                        }
                    }
                } else {
                    if (uiState.visibleItems.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            EmptyLibraryPlaceholder(isScanning = uiState.syncStatus.isScanning)
                        }
                    } else {
                        items(
                            items = uiState.visibleItems,
                            key = { "book_${it.id}" },
                        ) { item ->
                            LibraryBookGridCard(
                                item = item,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope,
                                onClick = { onOpenDetails(item.id, "grid") },
                            )
                        }
                    }
                }
            }

            // 4. Material 3 Expressive Bottom Floating Toolbar
            HorizontalFloatingToolbar(
                expanded = isToolbarExpanded,
                colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .offset(y = (-12).dp)
                    .zIndex(2f),
                leadingContent = {
                    IconButton(onClick = onToggleSearch) {
                        Icon(
                            imageVector = GrimorioIcons.Search,
                            contentDescription = "Cerca",
                        )
                    }
                },
                trailingContent = {
                    IconButton(onClick = { showSortSheet = true }) {
                        Icon(
                            imageVector = GrimorioIcons.Sort,
                            contentDescription = "Ordina",
                        )
                    }
                },
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CategoryFilterPill(
                        label = "Tutti",
                        selected = uiState.categoryFilter == CategoryFilter.ALL,
                        onClick = { onCategoryFilterChange(CategoryFilter.ALL) },
                    )
                    CategoryFilterPill(
                        label = "Manga",
                        selected = uiState.categoryFilter == CategoryFilter.MANGA,
                        onClick = { onCategoryFilterChange(CategoryFilter.MANGA) },
                    )
                    CategoryFilterPill(
                        label = "Comics",
                        selected = uiState.categoryFilter == CategoryFilter.COMIC,
                        onClick = { onCategoryFilterChange(CategoryFilter.COMIC) },
                    )
                    CategoryFilterPill(
                        label = "Libri",
                        selected = uiState.categoryFilter == CategoryFilter.BOOK,
                        onClick = { onCategoryFilterChange(CategoryFilter.BOOK) },
                    )
                }
            }
        }
    }

    if (showSortSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSortSheet = false },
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

@Composable
private fun CategoryFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = CircleShape,
        label = {
            Text(
                text = label,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
        border = null,
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun ContinueReadingSection(
    items: List<LibraryItem>,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onCardClick: (LibraryItem) -> Unit,
    onResumeClick: (LibraryItem) -> Unit,
) {
    val highContrast = LocalUserPreferences.current.highContrast
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "Continua a leggere",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(
                items = items,
                key = { "continue_${it.id}" },
            ) { item ->
                Card(
                    onClick = { onCardClick(item) },
                    shape = RoundedCornerShape(24.dp),
                    border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    modifier = Modifier
                        .width(264.dp)
                        .height(132.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        with(sharedTransitionScope) {
                            BookCoverThumbnail(
                                coverPath = item.coverCachePath,
                                title = item.title,
                                contentDescription = item.talkBackDescription(),
                                hasError = item.hasError,
                                modifier = Modifier
                                    .aspectRatio(0.70f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .sharedElement(
                                        rememberSharedContentState(
                                            key = "cover_carousel_${item.id}",
                                        ),
                                        animatedVisibilityScope = animatedVisibilityScope,
                                        boundsTransform = rememberBoundsTransform(),
                                    ),
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize(),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val pageLabel = item.progress?.let {
                                    "Pag. ${it.currentPage + 1} di ${it.totalPages}"
                                } ?: ""
                                Text(
                                    text = pageLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                LinearProgressIndicator(
                                    progress = { item.progressPercent },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                )
                                Surface(
                                    onClick = { onResumeClick(item) },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        text = "Riprendi",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun LibraryBookGridCard(
    item: LibraryItem,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onClick: () -> Unit,
) {
    val highContrast = LocalUserPreferences.current.highContrast
    val coverShape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(coverShape)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.70f)
                .clip(coverShape)
                .then(
                    if (highContrast) Modifier.border(1.dp, MaterialTheme.colorScheme.outline, coverShape)
                    else Modifier,
                ),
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
                            rememberSharedContentState(
                                key = "cover_grid_${item.id}",
                            ),
                            animatedVisibilityScope = animatedVisibilityScope,
                            boundsTransform = rememberBoundsTransform(),
                        ),
                )
            }

            // Format / Category pill badge
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp),
            ) {
                Text(
                    text = categoryBadgeLabel(item.category),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }

            if (item.readingStatus == ReadingStatus.COMPLETED) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                ) {
                    Icon(
                        imageVector = GrimorioIcons.CheckCircle,
                        contentDescription = "Completato",
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier
                            .padding(4.dp)
                            .size(16.dp),
                    )
                }
            }

            if (item.progressPercent > 0f && item.readingStatus != ReadingStatus.COMPLETED) {
                LinearProgressIndicator(
                    progress = { item.progressPercent },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(5.dp),
                )
            }
        }

        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FolderGroupCard(
    group: LibraryFolderGroup,
    onClick: () -> Unit,
) {
    val highContrast = LocalUserPreferences.current.highContrast
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                val mainCover = group.previewCoverPaths.firstOrNull()
                if (mainCover != null) {
                    AsyncImage(
                        model = File(mainCover),
                        contentDescription = group.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = GrimorioIcons.Folder,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)),
                            ),
                        ),
                )

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                ) {
                    Text(
                        text = "${group.itemCount} vol.",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Text(
                text = group.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun BookCoverThumbnail(
    coverPath: String?,
    title: String,
    contentDescription: String,
    hasError: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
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
                    modifier = Modifier.size(32.dp),
                )
                Text(
                    text = if (hasError) "File corrotto" else title,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryPlaceholder(isScanning: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 64.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = GrimorioIcons.AutoStories,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = if (isScanning) "Indicizzazione dei tuoi libri…" else "Nessun volume trovato",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = if (isScanning) {
                "I volumi appariranno qui automaticamente in tempo reale."
            } else {
                "Aggiungi file CBZ, ZIP o PDF nella cartella scelta o cambia i filtri attivi."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun categoryBadgeLabel(category: BookCategory): String = when (category) {
    BookCategory.MANGA -> "Manga"
    BookCategory.COMIC -> "Comic"
    BookCategory.BOOK -> "Libro"
}
