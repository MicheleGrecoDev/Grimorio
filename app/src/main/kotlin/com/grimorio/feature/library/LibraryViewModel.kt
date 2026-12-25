package com.grimorio.feature.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grimorio.core.database.dao.LibraryDao
import com.grimorio.core.database.mapper.toDomain
import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.CategoryFilter
import com.grimorio.core.model.LibraryFolderGroup
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.LibrarySortOption
import com.grimorio.core.model.LibraryViewMode
import com.grimorio.core.model.ReadingStatus
import com.grimorio.core.model.util.NaturalSortComparator
import com.grimorio.core.storage.cover.CoverCacheManager
import com.grimorio.core.storage.preferences.LibraryPreferencesRepository
import com.grimorio.core.storage.sync.LibrarySyncScheduler
import com.grimorio.core.storage.sync.LibrarySyncStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    val continueReading: List<LibraryItem> = emptyList(),
    val visibleItems: List<LibraryItem> = emptyList(),
    val folderGroups: List<LibraryFolderGroup> = emptyList(),
    val selectedFolderPath: String? = null,
    val viewMode: LibraryViewMode = LibraryViewMode.ALL_FILES,
    val categoryFilter: CategoryFilter = CategoryFilter.ALL,
    val sortOption: LibrarySortOption = LibrarySortOption.TITLE_ASC,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val syncStatus: LibrarySyncStatus = LibrarySyncStatus(),
    val totalLibraryCount: Int = 0,
)

private data class FilterQueryState(
    val viewMode: LibraryViewMode = LibraryViewMode.ALL_FILES,
    val selectedFolderPath: String? = null,
    val categoryFilter: CategoryFilter = CategoryFilter.ALL,
    val sortOption: LibrarySortOption = LibrarySortOption.TITLE_ASC,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
)

class LibraryViewModel(
    libraryDao: LibraryDao,
    private val preferencesRepository: LibraryPreferencesRepository,
    private val syncScheduler: LibrarySyncScheduler,
    private val coverCacheManager: CoverCacheManager? = null,
) : ViewModel() {

    private val filterState = MutableStateFlow(FilterQueryState())

    private val allItemsFlow = libraryDao.observeAllItemsWithProgress()
        .map { list -> list.map { it.toDomain() } }

    private val continueReadingFlow = libraryDao.observeContinueReading(limit = 15)
        .map { list -> list.map { it.toDomain() } }

    val uiState: StateFlow<LibraryUiState> = combine(
        allItemsFlow,
        continueReadingFlow,
        filterState,
        syncScheduler.syncStatusFlow,
    ) { allItems, continueItems, query, syncStatus ->
        val trimmedSearch = query.searchQuery.trim()

        val filtered = allItems.asSequence()
            .filter { item ->
                val matchesCategory = query.categoryFilter.category == null ||
                    item.category == query.categoryFilter.category
                val matchesSearch = trimmedSearch.isEmpty() ||
                    item.title.contains(trimmedSearch, ignoreCase = true) ||
                    (item.seriesName?.contains(trimmedSearch, ignoreCase = true) == true) ||
                    (item.author?.contains(trimmedSearch, ignoreCase = true) == true) ||
                    item.fileName.contains(trimmedSearch, ignoreCase = true)
                matchesCategory && matchesSearch
            }
            .toList()

        val sortedItems = sortItems(filtered, query.sortOption)

        val folderGroups = buildFolderGroups(sortedItems)

        val displayedItems = if (query.viewMode == LibraryViewMode.FOLDERS && query.selectedFolderPath != null) {
            sortedItems.filter { it.folderPath == query.selectedFolderPath }
        } else {
            sortedItems
        }

        LibraryUiState(
            continueReading = continueItems,
            visibleItems = displayedItems,
            folderGroups = folderGroups,
            selectedFolderPath = query.selectedFolderPath,
            viewMode = query.viewMode,
            categoryFilter = query.categoryFilter,
            sortOption = query.sortOption,
            searchQuery = query.searchQuery,
            isSearchActive = query.isSearchActive,
            syncStatus = syncStatus,
            totalLibraryCount = allItems.size,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState(),
    )

    fun setViewMode(mode: LibraryViewMode) {
        filterState.update {
            it.copy(
                viewMode = mode,
                selectedFolderPath = if (mode == LibraryViewMode.ALL_FILES) null else it.selectedFolderPath,
            )
        }
    }

    fun openFolder(folderPath: String) {
        filterState.update {
            it.copy(viewMode = LibraryViewMode.FOLDERS, selectedFolderPath = folderPath)
        }
    }

    fun closeSelectedFolder() {
        filterState.update { it.copy(selectedFolderPath = null) }
    }

    fun setCategoryFilter(filter: CategoryFilter) {
        filterState.update { it.copy(categoryFilter = filter) }
    }

    fun setSortOption(option: LibrarySortOption) {
        filterState.update { it.copy(sortOption = option) }
    }

    fun toggleSearch() {
        filterState.update {
            val nextActive = !it.isSearchActive
            it.copy(
                isSearchActive = nextActive,
                searchQuery = if (!nextActive) "" else it.searchQuery,
            )
        }
    }

    fun updateSearchQuery(query: String) {
        filterState.update { it.copy(searchQuery = query) }
    }

    fun triggerManualRescan() {
        syncScheduler.enqueueImmediateSync(replaceExisting = true)
    }

    fun onChangeLibraryFolder(newTreeUri: Uri?) {
        if (newTreeUri == null) return
        viewModelScope.launch {
            runCatching {
                preferencesRepository.persistLibraryTreeUri(newTreeUri)
                syncScheduler.enqueueImmediateSync(treeUri = newTreeUri, replaceExisting = true)
            }
        }
    }

    private fun sortItems(
        items: List<LibraryItem>,
        option: LibrarySortOption,
    ): List<LibraryItem> = when (option) {
        LibrarySortOption.TITLE_ASC -> items.sortedWith { a, b ->
            NaturalSortComparator.compare(a.title, b.title)
        }
        LibrarySortOption.RECENTLY_READ -> items.sortedWith(
            compareByDescending<LibraryItem> { it.progress?.lastReadTimestamp ?: 0L }
                .thenComparator { a, b -> NaturalSortComparator.compare(a.title, b.title) },
        )
        LibrarySortOption.RECENTLY_MODIFIED -> items.sortedWith(
            compareByDescending<LibraryItem> { it.lastModified }
                .thenComparator { a, b -> NaturalSortComparator.compare(a.title, b.title) },
        )
        LibrarySortOption.VOLUME_ASC -> items.sortedWith { a, b ->
            val seriesCmp = NaturalSortComparator.compare(
                a.seriesName ?: a.folderPath,
                b.seriesName ?: b.folderPath,
            )
            if (seriesCmp != 0) {
                seriesCmp
            } else {
                val volCmp = compareValues(a.volumeNumber ?: Float.MAX_VALUE, b.volumeNumber ?: Float.MAX_VALUE)
                if (volCmp != 0) volCmp else NaturalSortComparator.compare(a.title, b.title)
            }
        }
        LibrarySortOption.FILE_SIZE_DESC -> items.sortedByDescending { it.fileSize }
    }

    private fun buildFolderGroups(items: List<LibraryItem>): List<LibraryFolderGroup> {
        return items.groupBy { it.folderPath }
            .map { (folderPath, groupItems) ->
                val displayName = folderPath.trim('/')
                    .substringAfterLast('/', missingDelimiterValue = folderPath.trim('/'))
                    .ifBlank { "Cartella Principale" }

                val dominantCategory = groupItems
                    .groupingBy { it.category }
                    .eachCount()
                    .maxByOrNull { it.value }
                    ?.key ?: BookCategory.COMIC

                val sortedGroup = groupItems.sortedWith { a, b ->
                    val volCmp = compareValues(
                        a.volumeNumber ?: Float.MAX_VALUE,
                        b.volumeNumber ?: Float.MAX_VALUE,
                    )
                    if (volCmp != 0) volCmp else NaturalSortComparator.compare(a.title, b.title)
                }

                val externalFolderCover = coverCacheManager?.getCachedFolderCoverPath(folderPath)
                val previewCovers = buildList {
                    if (!externalFolderCover.isNullOrBlank()) add(externalFolderCover)
                    for (item in sortedGroup) {
                        val c = item.coverCachePath
                        if (!c.isNullOrBlank() && c !in this) add(c)
                        if (size >= 3) break
                    }
                }

                LibraryFolderGroup(
                    folderPath = folderPath,
                    displayName = displayName,
                    itemCount = sortedGroup.size,
                    completedCount = sortedGroup.count { it.readingStatus == ReadingStatus.COMPLETED },
                    previewCoverPaths = previewCovers,
                    dominantCategory = dominantCategory,
                    items = sortedGroup,
                )
            }
            .sortedWith { a, b -> NaturalSortComparator.compare(a.displayName, b.displayName) }
    }
}
