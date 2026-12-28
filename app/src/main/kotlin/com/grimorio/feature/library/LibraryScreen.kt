package com.grimorio.feature.library

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import coil3.request.ImageRequest
import coil3.size.Size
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
import com.grimorio.app.ui.theme.LocalReduceMotion
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.app.ui.theme.elasticPressScale
import com.grimorio.app.ui.theme.enchantedGrimorioBorder
import com.grimorio.app.ui.theme.rememberBoundsTransform
import com.grimorio.app.ui.theme.staggeredEntry
import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.LibraryFolderGroup
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.ReadingStatus
import com.grimorio.core.model.util.NaturalSortComparator
import com.grimorio.core.preferences.HomeCardDensity
import com.grimorio.core.preferences.HomeClickBehavior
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
    onOpenReaderDirect: (itemId: Long) -> Unit = { onOpenDetails(it, "grid") },
    onOpenSettings: () -> Unit,
) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val userPrefs = LocalUserPreferences.current

    val viewModel: LibraryViewModel = viewModel {
        LibraryViewModel(
            libraryDao = container.libraryDao,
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
    val readableRootFolderPath by updaterViewModel.readableRootFolderPath.collectAsStateWithLifecycle()

    val rootFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { uri ->
            if (uri == null) {
                container.syncScheduler.cancelFolderSelectionTransition()
            } else {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                updaterViewModel.onRootLibraryFolderChanged(uri)
            }
        },
    )

    // Rilevamento automatico all'arrivo in Home (se abilitato) e ripresa installazione APK se autorizzato
    DisposableEffect(lifecycleOwner, userPrefs.autoScanOnStartup) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (userPrefs.autoScanOnStartup) {
                    container.syncScheduler.enqueueImmediateSync(replaceExisting = false)
                }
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

    val handlePrimaryItemClick: (Long, String) -> Unit = { itemId, origin ->
        if (userPrefs.homeClickBehavior == HomeClickBehavior.OPEN_READER) {
            onOpenReaderDirect(itemId)
        } else {
            onOpenDetails(itemId, origin)
        }
    }

    LibraryScreen(
        uiState = uiState,
        updaterState = updaterState,
        readableRootFolderPath = readableRootFolderPath,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        onOpenDetails = onOpenDetails,
        onPrimaryItemClick = handlePrimaryItemClick,
        onOpenFolder = viewModel::openFolder,
        onCloseFolder = viewModel::closeSelectedFolder,
        onPickLibraryFolder = {
            container.syncScheduler.beginFolderSelectionTransition()
            rootFolderPickerLauncher.launch(null)
        },
        onCheckUpdatesClick = updaterViewModel::checkForUpdates,
        onUpdaterSnackbarShown = updaterViewModel::consumeSnackbar,
        onOpenSettings = onOpenSettings,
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
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun LibraryScreen(
    uiState: LibraryUiState,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onOpenDetails: (itemId: Long, origin: String) -> Unit,
    onPrimaryItemClick: (itemId: Long, origin: String) -> Unit = onOpenDetails,
    onOpenFolder: (String) -> Unit,
    onCloseFolder: () -> Unit,
    onOpenSettings: () -> Unit,
    updaterState: UpdaterUiState = UpdaterUiState(),
    readableRootFolderPath: String = "",
    onPickLibraryFolder: () -> Unit = {},
    onCheckUpdatesClick: () -> Unit = {},
    onUpdaterSnackbarShown: () -> Unit = {},
) {
    val reduceMotion = LocalReduceMotion.current
    val snackbarHostState = remember { SnackbarHostState() }
    var activeSeriesCategoryName by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(updaterState.snackbarMessage) {
        val msg = updaterState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onUpdaterSnackbarShown()
    }

    // Transizione fluida Material 3 Expressive + molla Fantasy tra 01 · Home e 05/06 · Cartella Serie
    AnimatedContent(
        targetState = uiState.selectedFolderPath,
        transitionSpec = {
            if (reduceMotion) {
                EnterTransition.None togetherWith ExitTransition.None
            } else if (targetState != null) {
                (slideInHorizontally(
                    initialOffsetX = { it / 7 },
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) + fadeIn(
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                ) + scaleIn(
                    initialScale = 0.96f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )) togetherWith
                    (slideOutHorizontally(
                        targetOffsetX = { -it / 9 },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ) + fadeOut(
                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                    ) + scaleOut(
                        targetScale = 0.98f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ))
            } else {
                (slideInHorizontally(
                    initialOffsetX = { -it / 9 },
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) + fadeIn(
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                ) + scaleIn(
                    initialScale = 0.98f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )) togetherWith
                    (slideOutHorizontally(
                        targetOffsetX = { it / 7 },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ) + fadeOut(
                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                    ) + scaleOut(
                        targetScale = 0.96f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ))
            }
        },
        label = "home_series_transition",
    ) { selectedFolderPath ->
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
                onOpenDetails = { itemId -> onPrimaryItemClick(itemId, "grid") },
            )
        } else {
            HomeMainContent(
                uiState = uiState,
                updaterState = updaterState,
                readableRootFolderPath = readableRootFolderPath,
                snackbarHostState = snackbarHostState,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                onOpenDetails = onOpenDetails,
                onPrimaryItemClick = onPrimaryItemClick,
                onOpenSeriesFolder = { category, folderPath ->
                    activeSeriesCategoryName = category.name
                    onOpenFolder(folderPath)
                },
                onPickLibraryFolder = onPickLibraryFolder,
                onCheckUpdatesClick = onCheckUpdatesClick,
                onOpenSettings = onOpenSettings,
            )
        }
    }
}

// ───────────────────────────── 01 · HOME (Essenziale) ─────────────────────────────

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun HomeMainContent(
    uiState: LibraryUiState,
    updaterState: UpdaterUiState,
    readableRootFolderPath: String,
    snackbarHostState: SnackbarHostState,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onOpenDetails: (itemId: Long, origin: String) -> Unit,
    onPrimaryItemClick: (itemId: Long, origin: String) -> Unit,
    onOpenSeriesFolder: (BookCategory, String) -> Unit,
    onPickLibraryFolder: () -> Unit,
    onCheckUpdatesClick: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val singleBooks = uiState.singleBooks
    val comicSeriesGroups = uiState.comicSeriesGroups
    val mangaSeriesGroups = uiState.mangaSeriesGroups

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
                onCheckUpdatesClick = onCheckUpdatesClick,
            )
        },
        bottomBar = {
            GrimorioHomeBottomBar(
                onOpenSettings = onOpenSettings,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 10.dp,
                bottom = 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(22.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (uiState.syncStatus.lastError != null && uiState.totalLibraryCount > 0) {
                item(key = "sync_error_banner") {
                    PermissionErrorBannerCard(
                        errorMessage = uiState.syncStatus.lastError,
                        needsFolderPermission = uiState.syncStatus.needsFolderPermission,
                        onPickFolder = onPickLibraryFolder,
                    )
                }
            }

            if (uiState.totalLibraryCount == 0 && uiState.visibleItems.isEmpty()) {
                item(key = "empty_library") {
                    EmptyLibraryPlaceholder(
                        isScanning = uiState.syncStatus.isScanning,
                        folderPathLabel = readableRootFolderPath,
                        errorMessage = uiState.syncStatus.lastError,
                        needsFolderPermission = uiState.syncStatus.needsFolderPermission,
                        onPickFolder = onPickLibraryFolder,
                    )
                }
            } else {
                // Card Hero "In lettura" (solo se c'è almeno un contenuto iniziato)
                if (uiState.continueReading.isNotEmpty()) {
                    item(key = "hero_continue_reading") {
                        InReadingHeroSection(
                            items = uiState.continueReading,
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            onCardClick = { item -> onPrimaryItemClick(item.id, "carousel") },
                            onOpenContentDetails = { item -> onOpenDetails(item.id, "carousel") },
                        )
                    }
                }

                // Sezione 1 — "I miei libri" ("File singoli")
                item(key = "section_books") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.animateContentSize(
                            animationSpec = if (reduceMotion) snap() else spring(stiffness = Spring.StiffnessMediumLow),
                        ),
                    ) {
                        GrimorioSectionHeader(
                            title = "I miei libri",
                            subtitle = "File singoli",
                        )
                        if (singleBooks.isEmpty()) {
                            SectionEmptyHintCard("Nessun libro singolo (EPUB / PDF) rilevato nella cartella.")
                        } else {
                            BooksHorizontalRow(
                                books = singleBooks,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope,
                                onBookClick = { item -> onPrimaryItemClick(item.id, "grid") },
                            )
                        }
                    }
                }

                // Sezione 2 — "I miei comics" ("Cartelle di serie")
                item(key = "section_comics_header") {
                    GrimorioSectionHeader(
                        title = "I miei comics",
                        subtitle = "Cartelle di serie",
                    )
                }
                if (comicSeriesGroups.isEmpty()) {
                    item(key = "section_comics_empty") {
                        SectionEmptyHintCard(
                            text = "Nessuna serie comics rilevata nella cartella.",
                            containerColor = GrimorioTheme.extendedColors.comicsContainer,
                        )
                    }
                } else {
                    itemsIndexed(
                        items = comicSeriesGroups,
                        key = { _, g -> "comic_series_${g.folderPath}" },
                    ) { idx, group ->
                        GrimorioSeriesCard(
                            title = group.displayName,
                            subtitle = formatSeriesRangeAndFormats(group.items),
                            isComicsAccent = true,
                            onClick = { onOpenSeriesFolder(BookCategory.COMIC, group.folderPath) },
                            modifier = Modifier.staggeredEntry(idx + 1),
                        )
                    }
                }

                // Sezione 3 — "I miei manga" ("Solo serie")
                item(key = "section_manga_header") {
                    GrimorioSectionHeader(
                        title = "I miei manga",
                        subtitle = "Solo serie",
                    )
                }
                if (mangaSeriesGroups.isEmpty()) {
                    item(key = "section_manga_empty") {
                        SectionEmptyHintCard("Nessuna serie manga rilevata nella cartella.")
                    }
                } else {
                    itemsIndexed(
                        items = mangaSeriesGroups,
                        key = { _, g -> "manga_series_${g.folderPath}" },
                    ) { idx, group ->
                        GrimorioSeriesCard(
                            title = group.displayName,
                            subtitle = formatSeriesRangeAndFormats(group.items),
                            isComicsAccent = false,
                            onClick = { onOpenSeriesFolder(BookCategory.MANGA, group.folderPath) },
                            modifier = Modifier.staggeredEntry(idx + 2),
                        )
                    }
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
    onCheckUpdatesClick: () -> Unit,
) {
    val ext = GrimorioTheme.extendedColors
    val highContrast = LocalUserPreferences.current.highContrast
    val reduceMotion = LocalReduceMotion.current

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

            // Indicatore discreto durante l'indicizzazione automatica in background
            AnimatedVisibility(
                visible = isScanning,
                enter = if (reduceMotion) EnterTransition.None else expandVertically() + fadeIn(),
                exit = if (reduceMotion) ExitTransition.None else shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                ) {
                    val label = if (scanTotal > 0) {
                        "Aggiornamento libreria ($scanProcessed/$scanTotal): ${scanFileName.orEmpty()}"
                    } else {
                        "Lettura contenuti dalla cartella libreria…"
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
                                .height(4.dp)
                                .clip(CircleShape),
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape),
                        )
                    }
                }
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

// ───────────────────────────── Hero Card "In lettura" ─────────────────────────────

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun InReadingHeroSection(
    items: List<LibraryItem>,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onCardClick: (LibraryItem) -> Unit,
    onOpenContentDetails: (LibraryItem) -> Unit,
) {
    if (items.size == 1) {
        InReadingHeroCard(
            item = items.first(),
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
            onCardClick = { onCardClick(items.first()) },
            onOpenContentDetails = { onOpenContentDetails(items.first()) },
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
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    onCardClick = { onCardClick(item) },
                    onOpenContentDetails = { onOpenContentDetails(item) },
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
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onCardClick: () -> Unit,
    onOpenContentDetails: () -> Unit,
) {
    val ext = GrimorioTheme.extendedColors
    val highContrast = LocalUserPreferences.current.highContrast
    val heroInteraction = remember { MutableInteractionSource() }

    Card(
        onClick = onCardClick,
        interactionSource = heroInteraction,
        shape = GrimorioShapes.HeroCard,
        border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
        colors = CardDefaults.cardColors(
            containerColor = ext.heroContainer,
            contentColor = ext.onHeroContainer,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .staggeredEntry(0)
            .elasticPressScale(heroInteraction)
            .enchantedGrimorioBorder(shape = GrimorioShapes.HeroCard, borderWidth = 1.5.dp),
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
                    onClick = onOpenContentDetails,
                    shape = GrimorioShapes.Pill,
                    color = ext.onHeroContainer.copy(alpha = 0.16f),
                    contentColor = ext.onHeroContainer,
                ) {
                    Text(
                        text = "Apri scheda →",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = ext.onHeroContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }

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
                        val context = LocalContext.current
                        val heroCoverRequest = remember(item.coverCachePath) {
                            ImageRequest.Builder(context)
                                .data(File(item.coverCachePath))
                                .size(Size(320, 460))
                                .build()
                        }
                        AsyncImage(
                            model = heroCoverRequest,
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
    val userPrefs = LocalUserPreferences.current
    val highContrast = userPrefs.highContrast
    val cardWidth = when (userPrefs.homeCardDensity) {
        HomeCardDensity.COMPACT -> 132.dp
        HomeCardDensity.BALANCED -> 152.dp
        HomeCardDensity.SPACIOUS -> 176.dp
    }

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(
            items = books,
            key = { _, it -> "book_card_${it.id}" },
        ) { idx, item ->
            val bookInteraction = remember { MutableInteractionSource() }
            Card(
                onClick = { onBookClick(item) },
                interactionSource = bookInteraction,
                shape = RoundedCornerShape(22.dp),
                border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                modifier = Modifier
                    .width(cardWidth)
                    .staggeredEntry(idx + 1)
                    .elasticPressScale(bookInteraction),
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

                        if (userPrefs.showHomeFormatBadges) {
                            GrimorioPillBadge(
                                text = item.format.name,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.94f),
                                contentColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(8.dp),
                            )
                        }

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
                                    contentDescription = "Terminato",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier
                                        .padding(4.dp)
                                        .size(13.dp),
                                )
                            }
                        }

                        if (userPrefs.showHomeProgressBars && item.progressPercent > 0f && item.readingStatus != ReadingStatus.COMPLETED) {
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

    val rawVolumes = remember(folderGroup, fallbackItems, folderPath, sectionCategory) {
        val base = folderGroup?.items ?: fallbackItems.filter { it.folderPath == folderPath }
        val byCat = base.filter { it.category == sectionCategory }
        byCat.ifEmpty { base }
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

            itemsIndexed(
                items = sortedVolumes,
                key = { _, item -> "series_vol_${item.id}" },
            ) { index, item ->
                val naturalIndex = if (ascendingOrder) index + 1 else (sortedVolumes.size - index)
                val badgeNumber = formatTwoDigitVolume(item.volumeNumber, fallbackIndexOneBased = naturalIndex)
                val progressTag = when {
                    item.readingStatus == ReadingStatus.COMPLETED -> " · Terminato"
                    item.progressPercent > 0f -> " · ${(item.progressPercent * 100).toInt()}%"
                    else -> ""
                }

                val volInteraction = remember { MutableInteractionSource() }
                Card(
                    onClick = { onOpenDetails(item.id) },
                    interactionSource = volInteraction,
                    shape = GrimorioShapes.ListCard,
                    border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .staggeredEntry(index + 1)
                        .elasticPressScale(volInteraction),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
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

// ───────────────────── Shared Thumbnail, Permission Banner & Empty State ─────────────────────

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
            val context = LocalContext.current
            val thumbRequest = remember(coverPath) {
                ImageRequest.Builder(context)
                    .data(File(coverPath))
                    .size(Size(360, 520))
                    .build()
            }
            AsyncImage(
                model = thumbRequest,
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
                    text = if (hasError) "File illeggibile" else title,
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
private fun PermissionErrorBannerCard(
    errorMessage: String,
    needsFolderPermission: Boolean = true,
    onPickFolder: () -> Unit,
) {
    Card(
        shape = GrimorioShapes.ListCard,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = GrimorioIcons.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = if (needsFolderPermission) {
                        "Permesso cartella libreria richiesto"
                    } else {
                        "Errore durante la scansione"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Button(
                onClick = onPickFolder,
                shape = GrimorioShapes.Pill,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
            ) {
                Icon(
                    imageVector = GrimorioIcons.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (needsFolderPermission) "Riseleziona cartella" else "Cambia cartella libreria",
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryPlaceholder(
    isScanning: Boolean,
    folderPathLabel: String = "",
    errorMessage: String? = null,
    needsFolderPermission: Boolean = false,
    onPickFolder: () -> Unit = {},
) {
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
                .padding(vertical = 36.dp, horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(
                        if (errorMessage != null) MaterialTheme.colorScheme.errorContainer
                        else MaterialTheme.colorScheme.surfaceContainer,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (errorMessage != null) GrimorioIcons.ErrorOutline else GrimorioIcons.AutoStories,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = if (errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = when {
                    isScanning -> "Rilevamento contenuti in corso…"
                    errorMessage != null && needsFolderPermission -> "Accesso alla cartella revocato"
                    errorMessage != null -> "Errore durante la scansione"
                    else -> "Nessun volume rilevato"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = when {
                    isScanning -> "I file CBZ, CBR, ZIP, PDF ed EPUB appariranno qui automaticamente."
                    errorMessage != null -> errorMessage
                    else -> "Inserisci file CBZ, CBR, ZIP, PDF o EPUB nella cartella selezionata oppure scegli la cartella corretta."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (folderPathLabel.isNotBlank()) {
                Surface(
                    shape = GrimorioShapes.Pill,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Text(
                        text = "Cartella: $folderPathLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
            if (!isScanning) {
                Button(
                    onClick = onPickFolder,
                    shape = GrimorioShapes.Pill,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 11.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Icon(
                        imageVector = GrimorioIcons.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (errorMessage != null) "Riseleziona cartella" else "Cambia cartella libreria",
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
