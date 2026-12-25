package com.grimorio.feature.collections

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grimorio.core.database.dao.LibraryDao
import com.grimorio.core.database.dao.ReadingHistoryDao
import com.grimorio.core.database.dao.ScrapbookDao
import com.grimorio.core.database.entity.ScrapbookEntryEntity
import com.grimorio.core.database.mapper.toDomain
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.ScrapbookEntryType
import com.grimorio.core.storage.scrapbook.ScrapbookStorageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ScrapbookBookGroup(
    val item: LibraryItem,
    val entries: List<ScrapbookEntryEntity>,
)

data class CollectionsUiState(
    val activeTab: Int = 0,
    val typeFilter: ScrapbookEntryType? = null,
    val searchQuery: String = "",
    val groups: List<ScrapbookBookGroup> = emptyList(),
    val totalScrapbookCount: Int = 0,
    val stats: ComputedReadingStats = ComputedReadingStats(0, 0, 0L, 0, 0, 0, emptyList()),
    val selectedDay: HeatmapDayCell? = null,
    val message: String? = null,
)

class CollectionsViewModel(
    initialTab: Int,
    libraryDao: LibraryDao,
    private val scrapbookDao: ScrapbookDao,
    readingHistoryDao: ReadingHistoryDao,
    private val scrapbookStorageManager: ScrapbookStorageManager,
) : ViewModel() {

    private val activeTab = MutableStateFlow(initialTab.coerceIn(0, 1))
    private val typeFilter = MutableStateFlow<ScrapbookEntryType?>(null)
    private val searchQuery = MutableStateFlow("")
    private val selectedDay = MutableStateFlow<HeatmapDayCell?>(null)
    private val message = MutableStateFlow<String?>(null)

    private val sinceMillis = System.currentTimeMillis() - 180L * 24L * 60L * 60L * 1000L

    private val uiControlsFlow = combine(
        activeTab,
        typeFilter,
        searchQuery,
        selectedDay,
        message,
    ) { tab, type, query, day, msg ->
        ControlsSnapshot(tab, type, query, day, msg)
    }

    val uiState: StateFlow<CollectionsUiState> = combine(
        libraryDao.observeAllItemsWithProgress(),
        scrapbookDao.observeAll(),
        readingHistoryDao.observeDailyStats(sinceMillis),
        readingHistoryDao.observeReadingSpeed(),
        uiControlsFlow,
    ) { itemsRelations, allEntries, dailyStats, speedStat, controls ->
        val itemsById = itemsRelations.associate { rel ->
            val domain = rel.toDomain()
            domain.id to domain
        }

        val trimmedQuery = controls.query.trim()
        val filteredEntries = allEntries.filter { entry ->
            val item = itemsById[entry.itemId] ?: return@filter false
            val matchesType = controls.type == null || entry.type == controls.type
            val matchesQuery = trimmedQuery.isEmpty() ||
                item.title.contains(trimmedQuery, ignoreCase = true) ||
                (entry.note?.contains(trimmedQuery, ignoreCase = true) == true) ||
                (entry.quoteText?.contains(trimmedQuery, ignoreCase = true) == true)
            matchesType && matchesQuery
        }

        val groups = filteredEntries
            .groupBy { it.itemId }
            .mapNotNull { (itemId, entries) ->
                val item = itemsById[itemId] ?: return@mapNotNull null
                ScrapbookBookGroup(
                    item = item,
                    entries = entries.sortedByDescending { it.createdAt },
                )
            }
            .sortedByDescending { g -> g.entries.maxOfOrNull { it.createdAt } ?: 0L }

        val computedStats = ReadingStatsCalculator.compute(
            dailyStats = dailyStats,
            speedStat = speedStat,
        )

        CollectionsUiState(
            activeTab = controls.tab,
            typeFilter = controls.type,
            searchQuery = controls.query,
            groups = groups,
            totalScrapbookCount = allEntries.size,
            stats = computedStats,
            selectedDay = controls.day,
            message = controls.msg,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CollectionsUiState(activeTab = initialTab.coerceIn(0, 1)),
    )

    private data class ControlsSnapshot(
        val tab: Int,
        val type: ScrapbookEntryType?,
        val query: String,
        val day: HeatmapDayCell?,
        val msg: String?,
    )

    fun setActiveTab(tab: Int) {
        activeTab.value = tab.coerceIn(0, 1)
    }

    fun setTypeFilter(type: ScrapbookEntryType?) {
        typeFilter.value = type
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun selectHeatmapDay(cell: HeatmapDayCell?) {
        selectedDay.value = cell
    }

    fun updateEntryNote(entryId: Long, newNote: String) {
        viewModelScope.launch {
            scrapbookDao.updateNote(entryId, newNote.trim().takeIf { it.isNotBlank() })
            message.value = "Nota aggiornata"
        }
    }

    fun deleteEntry(entry: ScrapbookEntryEntity) {
        viewModelScope.launch {
            scrapbookDao.delete(entry.id)
            scrapbookStorageManager.deleteScrapbookImage(entry.imageCachePath)
            message.value = "Elemento rimosso dallo Scrapbook"
        }
    }

    fun exportOrShareEntry(
        entry: ScrapbookEntryEntity,
        bookTitle: String,
        onLaunchIntent: (Intent) -> Unit,
    ) {
        viewModelScope.launch {
            if (entry.type == ScrapbookEntryType.TEXT_QUOTE) {
                val text = buildString {
                    append("«${entry.quoteText.orEmpty()}»\n")
                    append("— $bookTitle (Pag. ${entry.pageIndex + 1})")
                    if (!entry.note.isNullOrBlank()) {
                        append("\n\n${entry.note}")
                    }
                }
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                onLaunchIntent(Intent.createChooser(share, "Condividi citazione"))
            } else {
                val path = entry.imageCachePath
                if (path.isNullOrBlank()) {
                    message.value = "Immagine non trovata nella cache locale"
                    return@launch
                }
                val chooser = scrapbookStorageManager.buildExportShareIntent(
                    imageCachePath = path,
                    bookTitle = bookTitle,
                    pageIndex = entry.pageIndex,
                    note = entry.note,
                )
                if (chooser != null) {
                    onLaunchIntent(chooser)
                } else {
                    message.value = "Impossibile esportare l'immagine"
                }
            }
        }
    }

    fun consumeMessage() {
        message.value = null
    }
}
