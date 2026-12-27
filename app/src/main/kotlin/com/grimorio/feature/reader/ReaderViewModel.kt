package com.grimorio.feature.reader

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grimorio.core.database.dao.BookmarkDao
import com.grimorio.core.database.dao.LibraryDao
import com.grimorio.core.database.dao.PinnedReferenceDao
import com.grimorio.core.database.dao.ReaderSettingsOverrideDao
import com.grimorio.core.database.dao.ReadingHistoryDao
import com.grimorio.core.database.dao.ReadingProgressDao
import com.grimorio.core.database.entity.PinnedReferenceEntity
import com.grimorio.core.database.entity.ReaderSettingsOverrideEntity
import com.grimorio.core.database.entity.ReadingHistoryEntity
import com.grimorio.core.database.entity.ReadingProgressEntity
import com.grimorio.core.database.mapper.toDomain
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.ReaderOverrideTarget
import com.grimorio.core.model.ReaderScaleType
import com.grimorio.core.model.ReadingDirection
import com.grimorio.core.model.ReadingProgress
import com.grimorio.core.model.ReadingStatus
import com.grimorio.core.storage.cover.CoverCacheManager
import com.grimorio.engine.api.ReaderEngine
import com.grimorio.engine.api.ReaderEngineFactory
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
import java.io.FileNotFoundException
import java.io.IOException

@Immutable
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
    val isHudVisible: Boolean = true,
    val isSettingCover: Boolean = false,
    val snackbarMessage: String? = null,
    val pinnedReferences: List<PinnedReferenceEntity> = emptyList(),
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
    private val coverCacheManager: CoverCacheManager,
    private val engineFactory: ReaderEngineFactory,
    val volumeKeyController: VolumeKeyNavigationController,
) : ViewModel() {

    private val persistenceFlushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val pageSaveSignal = MutableStateFlow<Pair<Int, Int>?>(null)

    private var activeItemId: Long? = null
    private var lastInitialPageOverride: Int? = null
    private var activeEngine: ReaderEngine? = null
    private var observersJob: Job? = null

    private var sessionStartMs: Long? = null
    private val sessionPages = mutableSetOf<Int>()
    private var sessionLastPage = 0

    init {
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
                        "Permesso SAF mancante o revocato per questo file. Vai in Impostazioni → Cartella libreria e riconferma la cartella."
                    is FileNotFoundException ->
                        "File non trovato nella cartella libreria. Potrebbe essere stato spostato o eliminato."
                    is IOException ->
                        error.localizedMessage ?: "File illeggibile o corrotto durante l'apertura tramite SAF."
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
            val savedPage = if (domainItem.readingStatus == ReadingStatus.UNREAD) {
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

    fun onReaderResumed() {
        if (sessionStartMs == null && _uiState.value.item != null) {
            beginSession(_uiState.value.currentPage)
        }
    }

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
