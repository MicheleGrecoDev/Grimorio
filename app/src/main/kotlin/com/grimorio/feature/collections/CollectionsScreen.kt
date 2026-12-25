package com.grimorio.feature.collections

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.core.database.entity.ScrapbookEntryEntity
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.ScrapbookEntryType
import com.grimorio.core.model.util.formatDurationShort
import com.grimorio.feature.library.BookCoverThumbnail
import java.io.File

@Composable
fun CollectionsRoute(
    initialTab: Int = 0,
    onNavigateBack: () -> Unit,
    onOpenDetails: (Long) -> Unit,
    onOpenReaderAtPage: (itemId: Long, pageIndex: Int) -> Unit,
) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val vm: CollectionsViewModel = viewModel(key = "collections_$initialTab") {
        CollectionsViewModel(
            initialTab = initialTab,
            libraryDao = container.libraryDao,
            scrapbookDao = container.scrapbookDao,
            readingHistoryDao = container.readingHistoryDao,
            scrapbookStorageManager = container.scrapbookStorageManager,
        )
    }
    val uiState by vm.uiState.collectAsStateWithLifecycle()

    CollectionsScreen(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onTabChange = vm::setActiveTab,
        onTypeFilterChange = vm::setTypeFilter,
        onSearchQueryChange = vm::setSearchQuery,
        onSelectDay = vm::selectHeatmapDay,
        onOpenDetails = onOpenDetails,
        onOpenReaderAtPage = onOpenReaderAtPage,
        onUpdateNote = vm::updateEntryNote,
        onDeleteEntry = vm::deleteEntry,
        onExportEntry = { entry, title ->
            vm.exportOrShareEntry(entry, title) { intent ->
                runCatching { context.startActivity(intent) }
            }
        },
        onMessageShown = vm::consumeMessage,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionsScreen(
    uiState: CollectionsUiState,
    onNavigateBack: () -> Unit,
    onTabChange: (Int) -> Unit,
    onTypeFilterChange: (ScrapbookEntryType?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectDay: (HeatmapDayCell?) -> Unit,
    onOpenDetails: (Long) -> Unit,
    onOpenReaderAtPage: (Long, Int) -> Unit,
    onUpdateNote: (Long, String) -> Unit,
    onDeleteEntry: (ScrapbookEntryEntity) -> Unit,
    onExportEntry: (ScrapbookEntryEntity, String) -> Unit,
    onMessageShown: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var inspectedEntry by remember { mutableStateOf<Pair<LibraryItem, ScrapbookEntryEntity>?>(null) }

    LaunchedEffect(uiState.message) {
        val msg = uiState.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onMessageShown()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (uiState.activeTab == 0) "Scrapbook" else "Statistiche Locali",
                        fontWeight = FontWeight.Black,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(GrimorioIcons.ArrowBack, contentDescription = "Indietro")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                SegmentedButton(
                    selected = uiState.activeTab == 0,
                    onClick = { onTabChange(0) },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    icon = { Icon(GrimorioIcons.ContentCut, null, Modifier.size(18.dp)) },
                    label = { Text("Scrapbook (${uiState.totalScrapbookCount})", maxLines = 1) },
                )
                SegmentedButton(
                    selected = uiState.activeTab == 1,
                    onClick = { onTabChange(1) },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = { Icon(GrimorioIcons.BarChart, null, Modifier.size(18.dp)) },
                    label = { Text("Statistiche", maxLines = 1) },
                )
            }

            if (uiState.activeTab == 0) {
                ScrapbookGalleryContent(
                    uiState = uiState,
                    onTypeFilterChange = onTypeFilterChange,
                    onSearchQueryChange = onSearchQueryChange,
                    onOpenDetails = onOpenDetails,
                    onInspectEntry = { item, entry -> inspectedEntry = item to entry },
                )
            } else {
                ReadingStatsHeatmapContent(
                    stats = uiState.stats,
                    selectedDay = uiState.selectedDay,
                    onSelectDay = onSelectDay,
                )
            }
        }
    }

    inspectedEntry?.let { (book, entry) ->
        ScrapbookEntryInspectorSheet(
            book = book,
            entry = entry,
            onDismiss = { inspectedEntry = null },
            onJumpToPage = {
                inspectedEntry = null
                onOpenReaderAtPage(book.id, entry.pageIndex)
            },
            onSaveNote = { updatedNote ->
                onUpdateNote(entry.id, updatedNote)
                inspectedEntry = book to entry.copy(note = updatedNote.takeIf { it.isNotBlank() })
            },
            onExport = { onExportEntry(entry, book.title) },
            onDelete = {
                inspectedEntry = null
                onDeleteEntry(entry)
            },
        )
    }
}

@Composable
private fun ScrapbookGalleryContent(
    uiState: CollectionsUiState,
    onTypeFilterChange: (ScrapbookEntryType?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenDetails: (Long) -> Unit,
    onInspectEntry: (LibraryItem, ScrapbookEntryEntity) -> Unit,
) {
    val highContrast = LocalUserPreferences.current.highContrast
    val border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val filters = listOf<Pair<ScrapbookEntryType?, String>>(
                null to "Tutti",
                ScrapbookEntryType.IMAGE_CROP to "Vignette",
                ScrapbookEntryType.FULL_PAGE to "Pagine intere",
                ScrapbookEntryType.TEXT_QUOTE to "Citazioni",
            )
            filters.forEach { (type, label) ->
                FilterChip(
                    selected = uiState.typeFilter == type,
                    onClick = { onTypeFilterChange(type) },
                    shape = CircleShape,
                    label = { Text(label) },
                )
            }
        }

        if (uiState.totalScrapbookCount > 0 || uiState.searchQuery.isNotEmpty()) {
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchQueryChange,
                singleLine = true,
                shape = CircleShape,
                placeholder = { Text("Cerca per opera, nota o citazione…") },
                leadingIcon = { Icon(GrimorioIcons.Search, null) },
                trailingIcon = if (uiState.searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(GrimorioIcons.Close, "Pulisci")
                        }
                    }
                } else {
                    null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }

        if (uiState.groups.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = GrimorioIcons.ContentCut,
                        contentDescription = null,
                        modifier = Modifier.size(56.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = if (uiState.totalScrapbookCount == 0) {
                            "Lo Scrapbook è vuoto"
                        } else {
                            "Nessun elemento corrisponde ai filtri"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = "Durante la lettura tocca l'icona forbici nella barra superiore per salvare vignette, tavole intere o citazioni.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(uiState.groups, key = { "group_${it.item.id}" }) { group ->
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        border = border,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenDetails(group.item.id) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                BookCoverThumbnail(
                                    coverPath = group.item.coverCachePath,
                                    title = group.item.title,
                                    contentDescription = group.item.talkBackDescription(),
                                    hasError = group.item.hasError,
                                    modifier = Modifier
                                        .width(46.dp)
                                        .aspectRatio(0.70f)
                                        .clip(RoundedCornerShape(10.dp)),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = group.item.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${group.entries.size} elementi salvati",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }

                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(group.entries, key = { "entry_${it.id}" }) { entry ->
                                    ScrapbookEntryCard(
                                        entry = entry,
                                        border = border,
                                        onClick = { onInspectEntry(group.item, entry) },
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

@Composable
private fun ScrapbookEntryCard(
    entry: ScrapbookEntryEntity,
    border: BorderStroke?,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        border = border,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = Modifier
            .width(184.dp)
            .height(216.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (entry.type == ScrapbookEntryType.TEXT_QUOTE) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                        .padding(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            imageVector = GrimorioIcons.FormatQuote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "«${entry.quoteText.orEmpty()}»",
                            style = MaterialTheme.typography.bodySmall,
                            fontStyle = FontStyle.Italic,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color.Black),
                    contentAlignment = Alignment.Center,
                ) {
                    val imgFile = entry.imageCachePath?.let(::File)
                    if (imgFile != null && imgFile.exists()) {
                        AsyncImage(
                            model = imgFile,
                            contentDescription = "Ritaglio pagina ${entry.pageIndex + 1}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(GrimorioIcons.Image, null, tint = Color.White)
                    }
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = when (entry.type) {
                        ScrapbookEntryType.IMAGE_CROP -> "Vignetta • Pag. ${entry.pageIndex + 1}"
                        ScrapbookEntryType.FULL_PAGE -> "Tavola • Pag. ${entry.pageIndex + 1}"
                        ScrapbookEntryType.TEXT_QUOTE -> "Citazione • Pag. ${entry.pageIndex + 1}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (!entry.note.isNullOrBlank()) {
                    Text(
                        text = entry.note,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScrapbookEntryInspectorSheet(
    book: LibraryItem,
    entry: ScrapbookEntryEntity,
    onDismiss: () -> Unit,
    onJumpToPage: () -> Unit,
    onSaveNote: (String) -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    var editedNote by remember(entry.id, entry.note) { mutableStateOf(entry.note.orEmpty()) }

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
                text = book.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Pagina ${entry.pageIndex + 1}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )

            if (entry.type == ScrapbookEntryType.TEXT_QUOTE) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "«${entry.quoteText.orEmpty()}»",
                        style = MaterialTheme.typography.bodyLarge,
                        fontStyle = FontStyle.Italic,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            } else {
                val imgFile = entry.imageCachePath?.let(::File)
                if (imgFile != null && imgFile.exists()) {
                    AsyncImage(
                        model = imgFile,
                        contentDescription = "Immagine Scrapbook pagina ${entry.pageIndex + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color.Black),
                    )
                }
            }

            OutlinedTextField(
                value = editedNote,
                onValueChange = { editedNote = it },
                label = { Text("Nota personale") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            if (editedNote.trim() != entry.note.orEmpty()) {
                FilledTonalButton(
                    onClick = { onSaveNote(editedNote) },
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Salva modifica nota", fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onExport,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(GrimorioIcons.Share, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (entry.type == ScrapbookEntryType.TEXT_QUOTE) "Condividi" else "Esporta PNG",
                        fontWeight = FontWeight.Bold,
                    )
                }

                FilledTonalButton(
                    onClick = onJumpToPage,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(GrimorioIcons.PlayArrow, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Vai a Pag. ${entry.pageIndex + 1}", fontWeight = FontWeight.Bold)
                }
            }

            OutlinedButton(
                onClick = onDelete,
                shape = CircleShape,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(GrimorioIcons.DeleteOutline, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Elimina dallo Scrapbook", fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ReadingStatsHeatmapContent(
    stats: ComputedReadingStats,
    selectedDay: HeatmapDayCell?,
    onSelectDay: (HeatmapDayCell?) -> Unit,
) {
    val highContrast = LocalUserPreferences.current.highContrast
    val border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // KPI Summary Grid (2x2)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatKpiCard(
                label = "Velocità media",
                value = if (stats.pagesPerHour > 0) "${stats.pagesPerHour} pag/ora" else "—",
                subtitle = "Calcolata in locale",
                border = border,
                modifier = Modifier.weight(1f),
            )
            StatKpiCard(
                label = "Pagine lette",
                value = "${stats.totalPagesRead}",
                subtitle = "${stats.activeDaysCount} giorni attivi",
                border = border,
                modifier = Modifier.weight(1f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatKpiCard(
                label = "Tempo totale",
                value = if (stats.totalDurationMillis > 0L) formatDurationShort(stats.totalDurationMillis) else "0 min",
                subtitle = "Sessioni registrate",
                border = border,
                modifier = Modifier.weight(1f),
            )
            StatKpiCard(
                label = "Costanza (Streak)",
                value = "${stats.currentStreakDays} gg",
                subtitle = "Record: ${stats.bestStreakDays} giorni",
                border = border,
                modifier = Modifier.weight(1f),
            )
        }

        // GitHub-style Heatmap Card
        Card(
            shape = RoundedCornerShape(24.dp),
            border = border,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Calendario Attività (Ultime 20 settimane)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                )

                val scrollState = rememberScrollState()
                LaunchedEffect(stats.weeks.size) {
                    scrollState.scrollTo(scrollState.maxValue)
                }

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Weekday labels column (Lun, Mer, Ven, Dom)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(bottom = 2.dp),
                    ) {
                        Spacer(Modifier.height(16.dp))
                        val dayNames = listOf("L", "", "M", "", "V", "", "D")
                        dayNames.forEach { d ->
                            Box(
                                modifier = Modifier.height(14.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    text = d,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(scrollState),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        stats.weeks.forEach { week ->
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                horizontalAlignment = Alignment.Start,
                            ) {
                                Box(modifier = Modifier.height(16.dp)) {
                                    if (week.monthLabel != null) {
                                        Text(
                                            text = week.monthLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }

                                week.days.forEach { cell ->
                                    val cellColor = heatmapCellColor(cell.level, cell.isFuture)
                                    val isSelected = selectedDay?.dateIso == cell.dateIso
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(cellColor)
                                            .then(
                                                if (isSelected) {
                                                    Modifier.border(
                                                        1.5.dp,
                                                        MaterialTheme.colorScheme.onSurface,
                                                        RoundedCornerShape(4.dp),
                                                    )
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .semantics {
                                                contentDescription =
                                                    "${cell.displayDate}: ${cell.pagesRead} pagine lette"
                                            }
                                            .clickable(enabled = !cell.isFuture) {
                                                onSelectDay(cell)
                                            },
                                    )
                                }
                            }
                        }
                    }
                }

                // Legend + Selected Day Readout
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = selectedDay?.let { day ->
                            if (day.pagesRead > 0) {
                                "${day.displayDate}: ${day.pagesRead} pag. (${formatDurationShort(day.durationMillis)})"
                            } else {
                                "${day.displayDate}: nessuna lettura"
                            }
                        } ?: "Tocca un quadratino per il dettaglio giornaliero",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("Meno", style = MaterialTheme.typography.labelSmall)
                        (0..4).forEach { lvl ->
                            Box(
                                modifier = Modifier
                                    .size(11.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(heatmapCellColor(lvl, isFuture = false)),
                            )
                        }
                        Text("Più", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun heatmapCellColor(level: Int, isFuture: Boolean): Color {
    if (isFuture) return Color.Transparent
    val primary = MaterialTheme.colorScheme.primary
    return when (level) {
        0 -> MaterialTheme.colorScheme.surfaceContainerHighest
        1 -> primary.copy(alpha = 0.28f)
        2 -> primary.copy(alpha = 0.50f)
        3 -> primary.copy(alpha = 0.75f)
        else -> primary
    }
}

@Composable
private fun StatKpiCard(
    label: String,
    value: String,
    subtitle: String,
    border: BorderStroke?,
    modifier: Modifier = Modifier,
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        border = border,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
