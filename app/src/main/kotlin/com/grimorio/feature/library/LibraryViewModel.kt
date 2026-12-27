package com.grimorio.feature.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grimorio.core.database.dao.LibraryDao
import com.grimorio.core.database.mapper.toDomain
import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.LibraryFolderGroup
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.ReadingStatus
import com.grimorio.core.model.util.NaturalSortComparator
import com.grimorio.core.storage.cover.CoverCacheManager
import com.grimorio.core.storage.sync.LibrarySyncScheduler
import com.grimorio.core.storage.sync.LibrarySyncStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@Immutable
data class LibraryUiState(
    val continueReading: List<LibraryItem> = emptyList(),
    val singleBooks: List<LibraryItem> = emptyList(),
    val comicSeriesGroups: List<LibraryFolderGroup> = emptyList(),
    val mangaSeriesGroups: List<LibraryFolderGroup> = emptyList(),
    val folderGroups: List<LibraryFolderGroup> = emptyList(),
    val visibleItems: List<LibraryItem> = emptyList(),
    val selectedFolderPath: String? = null,
    val syncStatus: LibrarySyncStatus = LibrarySyncStatus(),
    val totalLibraryCount: Int = 0,
)

class LibraryViewModel(
    libraryDao: LibraryDao,
    syncScheduler: LibrarySyncScheduler,
    private val coverCacheManager: CoverCacheManager? = null,
) : ViewModel() {

    private val selectedFolderPathFlow = MutableStateFlow<String?>(null)

    private val allItemsFlow = libraryDao.observeAllItemsWithProgress()
        .map { list -> list.map { it.toDomain() } }

    private val continueReadingFlow = libraryDao.observeContinueReading(limit = 15)
        .map { list -> list.map { it.toDomain() } }

    val uiState: StateFlow<LibraryUiState> = combine(
        allItemsFlow,
        continueReadingFlow,
        selectedFolderPathFlow,
        syncScheduler.syncStatusFlow,
    ) { allItems, continueItems, selectedFolderPath, syncStatus ->
        val sortedItems = allItems.sortedWith { a, b ->
            NaturalSortComparator.compare(a.title, b.title)
        }

        val singleBooks = sortedItems.filter { it.category == BookCategory.BOOK }
        val folderGroups = buildFolderGroups(sortedItems)

        val comicSeriesGroups = folderGroups.mapNotNull { group ->
            val comicItems = group.items.filter { it.category == BookCategory.COMIC }
            if (comicItems.isEmpty()) null else group.copy(
                itemCount = comicItems.size,
                items = comicItems,
                dominantCategory = BookCategory.COMIC,
            )
        }

        val mangaSeriesGroups = folderGroups.mapNotNull { group ->
            val mangaItems = group.items.filter { it.category == BookCategory.MANGA }
            if (mangaItems.isEmpty()) null else group.copy(
                itemCount = mangaItems.size,
                items = mangaItems,
                dominantCategory = BookCategory.MANGA,
            )
        }

        LibraryUiState(
            continueReading = continueItems,
            singleBooks = singleBooks,
            comicSeriesGroups = comicSeriesGroups,
            mangaSeriesGroups = mangaSeriesGroups,
            folderGroups = folderGroups,
            visibleItems = sortedItems,
            selectedFolderPath = selectedFolderPath,
            syncStatus = syncStatus,
            totalLibraryCount = allItems.size,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState(),
    )

    fun openFolder(folderPath: String) {
        selectedFolderPathFlow.value = folderPath
    }

    fun closeSelectedFolder() {
        selectedFolderPathFlow.value = null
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
