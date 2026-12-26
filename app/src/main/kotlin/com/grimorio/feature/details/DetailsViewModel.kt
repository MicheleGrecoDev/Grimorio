package com.grimorio.feature.details

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grimorio.core.database.dao.BookmarkDao
import com.grimorio.core.database.dao.LibraryDao
import com.grimorio.core.database.dao.ReadingHistoryDao
import com.grimorio.core.database.dao.ReadingProgressDao
import com.grimorio.core.database.dao.ScrapbookDao
import com.grimorio.core.database.entity.ReadingProgressEntity
import com.grimorio.core.database.entity.ReadingSpeedStat
import com.grimorio.core.database.entity.ScrapbookEntryEntity
import com.grimorio.core.database.mapper.toDomain
import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.Bookmark
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.ReadingStatus
import com.grimorio.core.model.util.formatDurationShort
import com.grimorio.core.storage.cover.CoverCacheManager
import com.grimorio.engine.api.ReaderEngineFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class DetailsUiState(
    val isLoading: Boolean = true,
    val item: LibraryItem? = null,
    val bookmarks: List<Bookmark> = emptyList(),
    val scrapbookEntries: List<ScrapbookEntryEntity> = emptyList(),
    /** Always-ready counter such as `Pagina 12 di 180` or `Pagina 1 di 180`. */
    val pageCounterLabel: String = "Calcolo pagine…",
    /** Elapsed reading time and/or estimated remaining reading time. */
    val readingTimeLabel: String = "Calcolo stima…",
    val isSavingEdits: Boolean = false,
    val feedbackMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class DetailsViewModel(
    private val appContext: Context,
    private val libraryDao: LibraryDao,
    private val readingProgressDao: ReadingProgressDao,
    private val bookmarkDao: BookmarkDao,
    private val readingHistoryDao: ReadingHistoryDao,
    private val scrapbookDao: ScrapbookDao,
    private val coverCacheManager: CoverCacheManager,
    private val engineFactory: ReaderEngineFactory,
) : ViewModel() {

    private val currentItemId = MutableStateFlow<Long?>(null)
    private val savingFlag = MutableStateFlow(false)
    private val feedbackMessage = MutableStateFlow<String?>(null)
    private val inspectedPageCountIds = HashSet<Long>()

    val uiState: StateFlow<DetailsUiState> = currentItemId
        .filterNotNull()
        .flatMapLatest { itemId ->
            combine(
                libraryDao.observeItemWithProgressById(itemId).map { it?.toDomain() },
                bookmarkDao.observeBookmarksForItem(itemId).map { list -> list.map { it.toDomain() } },
                scrapbookDao.observeForItem(itemId),
                combine(
                    readingHistoryDao.observeReadingSpeed(),
                    readingHistoryDao.observeTotalDurationForItem(itemId),
                ) { speed, elapsed -> speed to elapsed },
                combine(savingFlag, feedbackMessage) { s, m -> s to m },
            ) { item, bookmarks, scrapbook, (speedStat, elapsedMillis), (isSaving, message) ->
                if (item != null && (item.progress?.totalPages ?: 0) <= 0) {
                    ensureTotalPagesPopulated(item)
                }

                DetailsUiState(
                    isLoading = false,
                    item = item,
                    bookmarks = bookmarks,
                    scrapbookEntries = scrapbook,
                    pageCounterLabel = buildPageCounterLabel(item),
                    readingTimeLabel = buildReadingTimeLabel(item, elapsedMillis, speedStat),
                    isSavingEdits = isSaving,
                    feedbackMessage = message,
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DetailsUiState(),
        )

    fun bindItemId(itemId: Long) {
        if (currentItemId.value != itemId) {
            currentItemId.value = itemId
        }
    }

    /**
     * On-demand SAF `openFileDescriptor` check so `Pagina X di Y` and reading time estimate
     * are populated immediately even for EPUBs or volumes scanned before page-count seeding.
     */
    private fun ensureTotalPagesPopulated(item: LibraryItem) {
        if (!inspectedPageCountIds.add(item.id)) return
        viewModelScope.launch(Dispatchers.IO) {
            val uri = runCatching { Uri.parse(item.uri) }.getOrNull() ?: return@launch
            val fastCount = runCatching {
                appContext.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    coverCacheManager.inspectPageCountQuickly(pfd, item.format)
                }
            }.getOrNull()

            val detectedPages = fastCount ?: runCatching {
                engineFactory.createForFormat(item.format).use { engine ->
                    engine.open(uri)
                    engine.getPageCount().takeIf { it > 0 }
                }
            }.getOrNull() ?: return@launch

            val existing = readingProgressDao.getProgress(item.id)
            if (existing == null) {
                readingProgressDao.upsertProgress(
                    ReadingProgressEntity(
                        itemId = item.id,
                        currentPage = 0,
                        totalPages = detectedPages,
                        locatorJson = null,
                        progressPercent = 0f,
                        lastReadTimestamp = 0L,
                        status = ReadingStatus.UNREAD,
                    ),
                )
            } else if (existing.totalPages <= 0) {
                readingProgressDao.upsertProgress(existing.copy(totalPages = detectedPages))
            }
        }
    }

    fun toggleCompletedStatus() {
        val item = uiState.value.item ?: return
        viewModelScope.launch {
            if (item.readingStatus == ReadingStatus.COMPLETED) {
                readingProgressDao.markUnread(item.id)
                feedbackMessage.value = "Segnato come da leggere"
            } else {
                readingProgressDao.markCompleted(item.id)
                feedbackMessage.value = "Segnato come letto"
            }
        }
    }

    fun saveMetadataOverrides(
        title: String,
        author: String,
        seriesName: String,
        volumeText: String,
        category: BookCategory,
        newCoverPickerUri: Uri?,
    ) {
        val item = uiState.value.item ?: return
        val cleanTitle = title.trim().ifBlank { item.title }
        val cleanAuthor = author.trim().takeIf { it.isNotBlank() }
        val cleanSeries = seriesName.trim().takeIf { it.isNotBlank() }
        val parsedVolume = volumeText.trim().replace(',', '.').toFloatOrNull()

        viewModelScope.launch {
            savingFlag.value = true
            val updatedCoverPath = if (newCoverPickerUri != null) {
                coverCacheManager.saveCustomCoverFromUri(
                    itemId = item.id,
                    sourceUri = newCoverPickerUri,
                    previousCoverPath = item.coverCachePath,
                )
            } else {
                null
            }

            libraryDao.updateUserMetadata(
                id = item.id,
                title = cleanTitle,
                author = cleanAuthor,
                seriesName = cleanSeries,
                volumeNumber = parsedVolume,
                category = category,
                coverCachePath = updatedCoverPath,
            )
            savingFlag.value = false
            feedbackMessage.value = "Metadati salvati in locale (file originale intatto)"
        }
    }

    fun setReadingStatus(status: ReadingStatus) {
        val item = uiState.value.item ?: return
        if (item.readingStatus == status) return
        viewModelScope.launch {
            when (status) {
                ReadingStatus.UNREAD -> readingProgressDao.markUnread(item.id)
                ReadingStatus.READING -> readingProgressDao.markReading(item.id)
                ReadingStatus.COMPLETED -> readingProgressDao.markCompleted(item.id)
            }
        }
    }

    fun clearItemHistory(resetProgress: Boolean) {
        val item = uiState.value.item ?: return
        viewModelScope.launch {
            readingHistoryDao.deleteItemHistory(item.id, resetProgress)
            feedbackMessage.value = if (resetProgress) {
                "Cronologia e avanzamento azzerati"
            } else {
                "Rimosso dalla cronologia"
            }
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            bookmarkDao.deleteBookmarkById(bookmarkId)
        }
    }

    fun consumeFeedbackMessage() {
        feedbackMessage.value = null
    }

    private fun buildPageCounterLabel(item: LibraryItem?): String {
        if (item == null) return "—"
        val progress = item.progress
        val total = progress?.totalPages ?: 0
        return when {
            total > 0 && item.readingStatus == ReadingStatus.COMPLETED ->
                "Pagina $total di $total (100%)"
            total > 0 && item.readingStatus == ReadingStatus.READING ->
                "Pagina ${(progress?.currentPage ?: 0) + 1} di $total (${((progress?.progressPercent ?: 0f) * 100).toInt()}%)"
            total > 0 ->
                "Pagina 1 di $total (Da iniziare)"
            item.readingStatus == ReadingStatus.COMPLETED ->
                "Completato"
            else ->
                "Pronto alla lettura"
        }
    }

    private fun buildReadingTimeLabel(
        item: LibraryItem?,
        elapsedMillis: Long,
        speedStat: ReadingSpeedStat,
    ): String {
        if (item == null) return "—"
        val elapsedPart = if (elapsedMillis >= 10_000L) {
            "${formatDurationShort(elapsedMillis)} letti"
        } else {
            null
        }

        if (item.readingStatus == ReadingStatus.COMPLETED) {
            return if (elapsedPart != null) "$elapsedPart • Completato ✓" else "Lettura completata ✓"
        }

        val progress = item.progress
        val totalPages = progress?.totalPages ?: 0
        if (totalPages <= 0) {
            return elapsedPart ?: "Apri il volume per iniziare"
        }

        val pagesReadSoFar = if (item.readingStatus == ReadingStatus.UNREAD) 0 else (progress?.currentPage ?: 0) + 1
        val remainingPages = (totalPages - pagesReadSoFar).coerceAtLeast(0)
        if (remainingPages == 0) {
            return if (elapsedPart != null) "$elapsedPart • Completato ✓" else "Lettura completata ✓"
        }

        val hasLocalSpeed = speedStat.totalDurationMillis >= 30_000L && speedStat.totalPages >= 3
        val pagesPerHour = if (hasLocalSpeed) {
            (speedStat.totalPages * 3_600_000.0 / speedStat.totalDurationMillis.toDouble()).coerceIn(10.0, 450.0)
        } else {
            when (item.category) {
                BookCategory.MANGA -> 90.0
                BookCategory.COMIC -> 65.0
                BookCategory.BOOK -> 40.0
            }
        }

        val estMillis = ((remainingPages / pagesPerHour) * 3_600_000.0).toLong().coerceAtLeast(60_000L)
        val remainingPart = if (item.readingStatus == ReadingStatus.UNREAD) {
            "Stima lettura: ~${formatDurationShort(estMillis)} (${pagesPerHour.roundToInt()} pag/ora)"
        } else {
            "~${formatDurationShort(estMillis)} rimanenti"
        }

        return if (elapsedPart != null) "$elapsedPart • $remainingPart" else remainingPart
    }
}
