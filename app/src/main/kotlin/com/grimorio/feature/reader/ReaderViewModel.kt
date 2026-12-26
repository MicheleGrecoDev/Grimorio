package com.grimorio.feature.reader

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grimorio.core.database.dao.BookmarkDao
import com.grimorio.core.database.dao.LibraryDao
import com.grimorio.core.database.dao.ReaderSettingsOverrideDao
import com.grimorio.core.database.dao.PinnedReferenceDao
import com.grimorio.core.database.dao.ReadingHistoryDao
import com.grimorio.core.database.dao.ReadingOrderDao
import com.grimorio.core.database.dao.ScrapbookDao
import com.grimorio.core.database.entity.PinnedReferenceEntity
import com.grimorio.core.database.dao.ReadingProgressDao
import com.grimorio.core.database.entity.ReadingHistoryEntity
import com.grimorio.core.database.entity.ReaderSettingsOverrideEntity
import com.grimorio.core.database.entity.ReadingProgressEntity
import com.grimorio.core.database.entity.ScrapbookEntryEntity
import com.grimorio.core.database.mapper.toDomain
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.ReaderOverrideTarget
import com.grimorio.core.model.ReaderScaleType
import com.grimorio.core.model.ReadingDirection
import com.grimorio.core.model.ReadingProgress
import com.grimorio.core.model.ScrapbookEntryType
import com.grimorio.core.storage.cover.CoverCacheManager
import com.grimorio.core.storage.scrapbook.ScrapbookStorageManager
import com.grimorio.engine.api.NormalizedRect
import com.grimorio.engine.api.ReaderEngine
import com.grimorio.engine.api.ReaderEngineFactory
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ReaderUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val item: LibraryItem? = null,
    val engine: ReaderEngine? = null,
    val documentKey: String = "",
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val readingDirection: ReadingDirection = ReadingDirection.LTR,
    val scaleType: ReaderScaleType = ReaderScaleType.FIT_WIDTH,
    val autoCrop: Boolean = false,
    val keepScreenOn: Boolean = true,
    val isFolderLevelOverride: Boolean = false,
    val bookmarkedPages: Set<Int> = emptySet(),
    val isHudVisible: Boolean = false,
    val isSettingCover: Boolean = false,
    val snackbarMessage: String? = null,
    val pinnedReferences: List<PinnedReferenceEntity> = emptyList(),
    /** "Prossimo nell'ordine": (itemId, title) resolved from the first Reading Order that has a successor. */
    val nextInOrder: Pair<Long, String>? = null,
) {
    val isCurrentPageBookmarked: Boolean
        get() = currentPage in bookmarkedPages
}

@OptIn(FlowPreview::class)
class ReaderViewModel(
    private val libraryDao: LibraryDao,
    private val readingProgressDao: ReadingProgressDao,
    private val settingsOverrideDao: ReaderSettingsOverrideDao,
    private val bookmarkDao: BookmarkDao,
    private val readingHistoryDao: ReadingHistoryDao,
    private val pinnedReferenceDao: PinnedReferenceDao,
    private val readingOrderDao: ReadingOrderDao,
    private val scrapbookDao: ScrapbookDao,
    private val coverCacheManager: CoverCacheManager,
    private val scrapbookStorageManager: ScrapbookStorageManager,
    private val engineFactory: ReaderEngineFactory,
    val volumeKeyController: VolumeKeyNavigationController,
) : ViewModel() {

    // Dedicated non-UI IO scope for guaranteed onPause / onCleared progress flushes
    private val persistenceFlushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val pageSaveSignal = MutableStateFlow<Pair<Int, Int>?>(null)

    private var activeItemId: Long? = null
    private var lastInitialPageOverride: Int? = null
    private var activeEngine: ReaderEngine? = null
    private var observersJob: Job? = null

    // Reading-session tracking (feeds Cronologia, heatmap and reading speed)
    private var sessionStartMs: Long? = null
    private val sessionPages = mutableSetOf<Int>()
    private var sessionLastPage = 0

    init {
        // Asynchronous progress persistence with 500ms debounce
        viewModelScope.launch {
            pageSaveSignal
                .debounce(PROGRESS_SAVE_DEBOUNCE_MS)
                .distinctUntilChanged()
                .collect { payload ->
                    if (payload != null) {
                        persistProgress(page = payload.first, total = payload.second)
                    }
                }
        }
    }

    fun retryOpenDocument() {
        val id = activeItemId ?: return
        activeEngine = null
        openDocument(itemId = id, initialPageOverride = lastInitialPageOverride, forceReload = true)
    }

    fun openDocument(itemId: Long, initialPageOverride: Int?, forceReload: Boolean = false) {
        if (!forceReload && activeItemId == itemId && activeEngine != null) return
        activeItemId = itemId
        lastInitialPageOverride = initialPageOverride

        observersJob?.cancel()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }

            val relation = withContext(Dispatchers.IO) {
                libraryDao.getItemWithProgressById(itemId)
            }
            val domainItem = relation?.toDomain()
            if (domainItem == null) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = "Volume non trovato nel database locale.")
                }
                return@launch
            }

            withContext(Dispatchers.IO) {
                activeEngine?.close()
                activeEngine = null
            }

            val parsedUri = runCatching { Uri.parse(domainItem.uri) }.getOrNull()
            if (parsedUri == null || domainItem.uri.isBlank()) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        item = domainItem,
                        errorMessage = "URI del file non valido nel database.",
                    )
                }
                return@launch
            }

            val engineResult = runCatching {
                val created = engineFactory.createForFormat(domainItem.format)
                created.open(parsedUri)
                created
            }

            engineResult.onFailure { error ->
                val userFriendlyError = when (error) {
                    is SecurityException ->
                        "Permesso SAF mancante o revocato per questo file. Vai in Impostazioni → Cartella Libreria e riconferma la cartella."
                    is IOException ->
                        error.localizedMessage ?: "Errore I/O durante l'apertura del file tramite SAF."
                    else ->
                        error.localizedMessage ?: "Impossibile aprire il documento (${error.javaClass.simpleName})."
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        item = domainItem,
                        errorMessage = userFriendlyError,
                    )
                }
                return@launch
            }

            val openedEngine = engineResult.getOrThrow()
            activeEngine = openedEngine
            if (domainItem.hasError) {
                withContext(Dispatchers.IO) {
                    libraryDao.markItemError(domainItem.id, hasError = false)
                }
            }
            val totalPages = openedEngine.getPageCount().coerceAtLeast(1)
            val savedPage = if (domainItem.readingStatus == com.grimorio.core.model.ReadingStatus.UNREAD) {
                0
            } else {
                domainItem.progress?.currentPage ?: 0
            }
            val startPage = (initialPageOverride ?: savedPage).coerceIn(0, totalPages - 1)

            _uiState.update {
                it.copy(
                    isLoading = false,
                    item = domainItem,
                    engine = openedEngine,
                    documentKey = "${domainItem.id}_${domainItem.lastModified}",
                    currentPage = startPage,
                    totalPages = totalPages,
                    readingDirection = domainItem.category.defaultReadingDirection(),
                )
            }

            // Queue initial progress record
            pageSaveSignal.value = startPage to totalPages
            beginSession(startPage)

            startReactiveObservers(domainItem)
        }
    }

    private fun startReactiveObservers(item: LibraryItem) {
        val itemTarget = ReaderOverrideTarget.forItem(item.id)
        val folderTarget = ReaderOverrideTarget.forFolder(item.folderPath)

        observersJob = viewModelScope.launch {
            launch {
                pinnedReferenceDao.observeForItem(item.id).collectLatest { pins ->
                    _uiState.update { it.copy(pinnedReferences = pins) }
                }
            }

            launch {
                val next = readingOrderDao.getOrderIdsContaining(item.id).firstNotNullOfOrNull { orderId ->
                    readingOrderDao.getNextInOrder(orderId, item.id)
                }
                _uiState.update { it.copy(nextInOrder = next?.let { n -> n.id to n.title }) }
            }

            launch {
                bookmarkDao.observeBookmarkedPageIndices(item.id).collectLatest { indices ->
                    _uiState.update { it.copy(bookmarkedPages = indices.toSet()) }
                }
            }

            launch {
                settingsOverrideDao.observeItemAndFolderOverrides(
                    itemTargetId = itemTarget,
                    folderTargetId = folderTarget,
                ).collectLatest { overrides ->
                    val itemOverride = overrides.firstOrNull { it.targetId == itemTarget }
                    val folderOverride = overrides.firstOrNull { it.targetId == folderTarget }
                    val resolved = itemOverride ?: folderOverride

                    _uiState.update { state ->
                        if (resolved != null) {
                            state.copy(
                                readingDirection = resolved.readingDirection,
                                scaleType = resolved.scaleType,
                                autoCrop = resolved.autoCrop,
                                keepScreenOn = resolved.keepScreenOn,
                                isFolderLevelOverride = itemOverride == null && folderOverride != null,
                            )
                        } else {
                            state.copy(
                                readingDirection = item.category.defaultReadingDirection(),
                                scaleType = ReaderScaleType.FIT_WIDTH,
                                autoCrop = false,
                                keepScreenOn = true,
                                isFolderLevelOverride = false,
                            )
                        }
                    }
                }
            }
        }
    }

    fun onPageChanged(newPage: Int) {
        val state = _uiState.value
        val total = state.totalPages
        if (total <= 0) return
        val clamped = newPage.coerceIn(0, total - 1)
        if (state.currentPage != clamped) {
            _uiState.update { it.copy(currentPage = clamped) }
        }
        pageSaveSignal.value = clamped to total
        if (sessionStartMs == null) beginSession(clamped)
        sessionPages += clamped
        sessionLastPage = clamped
    }

    private fun beginSession(page: Int) {
        sessionStartMs = System.currentTimeMillis()
        sessionPages.clear()
        sessionPages += page
        sessionLastPage = page
    }

    /** Called on ON_RESUME: a new session starts when the reader comes back to the foreground. */
    fun onReaderResumed() {
        if (sessionStartMs == null && _uiState.value.item != null) {
            beginSession(_uiState.value.currentPage)
        }
    }

    /** Closes the running session and stores it in `reading_history` (ignores accidental opens < 1 s). */
    private fun endSession(itemId: Long) {
        val start = sessionStartMs ?: return
        val now = System.currentTimeMillis()
        val entry = ReadingHistoryEntity(
            itemId = itemId,
            timestamp = now,
            pagesReadInSession = sessionPages.size,
            durationMillis = now - start,
            lastPageReached = sessionLastPage,
        )
        sessionStartMs = null
        sessionPages.clear()
        if (entry.durationMillis < MIN_SESSION_MS) return
        persistenceFlushScope.launch {
            withContext(NonCancellable) { readingHistoryDao.insertSession(entry) }
        }
    }

    /**
     * Immediate synchronous-trigger flush executed on `Lifecycle.Event.ON_PAUSE`
     * so progress is never lost if the user switches apps or locks the device.
     */
    fun flushProgressImmediately() {
        val state = _uiState.value
        val item = state.item ?: return
        val total = state.totalPages
        if (total <= 0) return
        val page = state.currentPage.coerceIn(0, total - 1)

        endSession(item.id)
        persistenceFlushScope.launch {
            withContext(NonCancellable) {
                persistProgressForItem(itemId = item.id, page = page, total = total)
            }
        }
    }

    fun pinCurrentPage(label: String) {
        val state = _uiState.value
        val item = state.item ?: return
        val page = state.currentPage
        viewModelScope.launch {
            pinnedReferenceDao.pin(
                PinnedReferenceEntity(
                    itemId = item.id,
                    pageIndex = page,
                    label = label.trim().ifBlank { "Pagina ${page + 1}" },
                ),
            )
            _uiState.update { it.copy(snackbarMessage = "Pagina ${page + 1} fissata come riferimento") }
        }
    }

    fun unpinPage(pageIndex: Int) {
        val item = _uiState.value.item ?: return
        viewModelScope.launch { pinnedReferenceDao.unpin(item.id, pageIndex) }
    }

    fun toggleHudVisibility() {
        _uiState.update { it.copy(isHudVisible = !it.isHudVisible) }
    }

    fun setHudVisibility(visible: Boolean) {
        _uiState.update { it.copy(isHudVisible = visible) }
    }

    fun toggleBookmarkOnCurrentPage() {
        val state = _uiState.value
        val item = state.item ?: return
        val page = state.currentPage
        viewModelScope.launch {
            val added = bookmarkDao.toggleBookmark(
                itemId = item.id,
                pageIndex = page,
            )
            _uiState.update {
                it.copy(
                    snackbarMessage = if (added) {
                        "Segnalibro aggiunto a pagina ${page + 1}"
                    } else {
                        "Segnalibro rimosso da pagina ${page + 1}"
                    },
                )
            }
        }
    }

    /**
     * Renders the currently visible page and saves it as the volume's custom WebP cover
     * ("Imposta questa pagina come copertina") without modifying the original archive/PDF.
     */
    fun setCurrentPageAsCover() {
        val state = _uiState.value
        val item = state.item ?: return
        val engine = state.engine ?: return
        val pageIndex = state.currentPage
        if (state.isSettingCover) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSettingCover = true) }
            runCatching {
                withContext(Dispatchers.IO) {
                    val bitmap = engine.renderPage(
                        pageIndex = pageIndex,
                        maxWidthPx = 900,
                        maxHeightPx = 1350,
                    )
                    try {
                        val savedPath = coverCacheManager.saveCustomCoverFromBitmap(
                            itemId = item.id,
                            pageBitmap = bitmap,
                            previousCoverPath = item.coverCachePath,
                        )
                        libraryDao.updateCustomCover(
                            id = item.id,
                            coverCachePath = savedPath,
                        )
                        savedPath
                    } finally {
                        bitmap.recycle()
                    }
                }
            }.onSuccess { newPath ->
                _uiState.update {
                    it.copy(
                        isSettingCover = false,
                        item = it.item?.copy(coverCachePath = newPath, isUserEdited = true),
                        snackbarMessage = "Pagina ${pageIndex + 1} impostata come copertina",
                    )
                }
            }.onFailure {
                _uiState.update {
                    it.copy(
                        isSettingCover = false,
                        snackbarMessage = "Impossibile salvare la copertina",
                    )
                }
            }
        }
    }

    fun updateReaderSettings(
        readingDirection: ReadingDirection,
        scaleType: ReaderScaleType,
        autoCrop: Boolean,
        keepScreenOn: Boolean,
        applyToFolder: Boolean,
    ) {
        val item = _uiState.value.item ?: return
        viewModelScope.launch {
            val targetId = if (applyToFolder) {
                // Remove item-specific override so folder override governs cleanly
                settingsOverrideDao.deleteOverride(ReaderOverrideTarget.forItem(item.id))
                ReaderOverrideTarget.forFolder(item.folderPath)
            } else {
                ReaderOverrideTarget.forItem(item.id)
            }
            settingsOverrideDao.upsertOverride(
                ReaderSettingsOverrideEntity(
                    targetId = targetId,
                    readingDirection = readingDirection,
                    scaleType = scaleType,
                    autoCrop = autoCrop,
                    keepScreenOn = keepScreenOn,
                ),
            )
        }
    }

    fun saveScrapbookFullPage(note: String?) {
        val state = _uiState.value
        val item = state.item ?: return
        val engine = state.engine ?: return
        val pageIndex = state.currentPage
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val bitmap = engine.renderPage(pageIndex, maxWidthPx = 1600, maxHeightPx = 2200)
                    val path = try {
                        scrapbookStorageManager.saveScrapbookBitmap(item.id, pageIndex, bitmap)
                    } finally {
                        bitmap.recycle()
                    }
                    scrapbookDao.insert(
                        ScrapbookEntryEntity(
                            itemId = item.id,
                            type = ScrapbookEntryType.FULL_PAGE,
                            imageCachePath = path,
                            quoteText = null,
                            pageIndex = pageIndex,
                            note = note,
                            createdAt = System.currentTimeMillis(),
                        ),
                    )
                }
            }.onSuccess {
                _uiState.update { it.copy(snackbarMessage = "Pagina ${pageIndex + 1} salvata nello Scrapbook") }
            }.onFailure {
                _uiState.update { it.copy(snackbarMessage = "Impossibile salvare la pagina nello Scrapbook") }
            }
        }
    }

    fun saveScrapbookCrop(cropRect: NormalizedRect, note: String?) {
        val state = _uiState.value
        val item = state.item ?: return
        val engine = state.engine ?: return
        val pageIndex = state.currentPage
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val bitmap = engine.renderPageRegion(
                        pageIndex = pageIndex,
                        cropRect = cropRect.clamped(),
                        targetWidthPx = 1400,
                        targetHeightPx = 1800,
                    )
                    val path = try {
                        scrapbookStorageManager.saveScrapbookBitmap(item.id, pageIndex, bitmap)
                    } finally {
                        bitmap.recycle()
                    }
                    scrapbookDao.insert(
                        ScrapbookEntryEntity(
                            itemId = item.id,
                            type = ScrapbookEntryType.IMAGE_CROP,
                            imageCachePath = path,
                            quoteText = null,
                            pageIndex = pageIndex,
                            note = note,
                            createdAt = System.currentTimeMillis(),
                        ),
                    )
                }
            }.onSuccess {
                _uiState.update { it.copy(snackbarMessage = "Ritaglio vignetta salvato nello Scrapbook") }
            }.onFailure {
                _uiState.update { it.copy(snackbarMessage = "Impossibile salvare il ritaglio") }
            }
        }
    }

    fun saveScrapbookQuote(quoteText: String, note: String?) {
        val state = _uiState.value
        val item = state.item ?: return
        val pageIndex = state.currentPage
        if (quoteText.isBlank()) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                scrapbookDao.insert(
                    ScrapbookEntryEntity(
                        itemId = item.id,
                        type = ScrapbookEntryType.TEXT_QUOTE,
                        imageCachePath = null,
                        quoteText = quoteText.trim(),
                        pageIndex = pageIndex,
                        note = note,
                        createdAt = System.currentTimeMillis(),
                    ),
                )
            }
            _uiState.update { it.copy(snackbarMessage = "Citazione salvata nello Scrapbook") }
        }
    }

    fun consumeSnackbarMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private suspend fun persistProgress(page: Int, total: Int) {
        val itemId = activeItemId ?: return
        persistProgressForItem(itemId = itemId, page = page, total = total)
    }

    private suspend fun persistProgressForItem(itemId: Long, page: Int, total: Int) {
        if (total <= 0) return
        val existing = readingProgressDao.getProgress(itemId)
        readingProgressDao.upsertProgress(
            ReadingProgressEntity(
                itemId = itemId,
                currentPage = page,
                totalPages = total,
                locatorJson = existing?.locatorJson,
                progressPercent = ReadingProgress.computePercent(page, total),
                lastReadTimestamp = System.currentTimeMillis(),
                status = ReadingProgress.resolveStatus(page, total),
            ),
        )
    }

    override fun onCleared() {
        flushProgressImmediately()
        val engineToClose = activeEngine
        activeEngine = null
        if (engineToClose != null) {
            persistenceFlushScope.launch {
                runCatching { engineToClose.close() }
            }
        }
        super.onCleared()
    }

    companion object {
        private const val PROGRESS_SAVE_DEBOUNCE_MS = 500L
        private const val MIN_SESSION_MS = 1_000L
    }
}
