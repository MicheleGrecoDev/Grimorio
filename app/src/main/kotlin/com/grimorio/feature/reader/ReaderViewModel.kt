package com.grimorio.feature.reader

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grimorio.core.database.dao.BookmarkDao
import com.grimorio.core.database.dao.LibraryDao
import com.grimorio.core.database.dao.PinnedReferenceDao
import com.grimorio.core.database.dao.ReaderSettingsOverrideDao
import com.grimorio.core.database.dao.ReadingHistoryDao
import com.grimorio.core.database.dao.ReadingProgressDao
import com.grimorio.core.database.dao.TextHighlightDao
import com.grimorio.core.database.entity.PinnedReferenceEntity
import com.grimorio.core.database.entity.ReaderSettingsOverrideEntity
import com.grimorio.core.database.entity.ReadingHistoryEntity
import com.grimorio.core.database.entity.ReadingProgressEntity
import com.grimorio.core.database.entity.TextHighlightEntity
import com.grimorio.core.database.mapper.toDomain
import com.grimorio.core.metadata.MobiAzw3Parser
import com.grimorio.core.metadata.SmartFilenameParser
import com.grimorio.core.model.BookFormat
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.ReaderOverrideTarget
import com.grimorio.core.model.ReaderScaleType
import com.grimorio.core.model.ReadingDirection
import com.grimorio.core.model.ReadingProgress
import com.grimorio.core.model.ReadingStatus
import com.grimorio.core.model.util.NextVolumeResolver
import com.grimorio.core.storage.cover.CoverCacheManager
import com.grimorio.core.storage.saf.SeekableSafDescriptor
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
import java.util.zip.ZipInputStream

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
    val isFullScreen: Boolean = false,
    val isSettingCover: Boolean = false,
    val isExternalDocument: Boolean = false,
    val snackbarMessage: String? = null,
    val pinnedReferences: List<PinnedReferenceEntity> = emptyList(),
    val highlights: List<TextHighlightEntity> = emptyList(),
    val nextVolume: LibraryItem? = null,
) {
    val isCurrentPageBookmarked: Boolean
        get() = currentPage in bookmarkedPages
}

@OptIn(FlowPreview::class)
class ReaderViewModel(
    private val appContext: Context,
    private val libraryDao: LibraryDao,
    private val readingProgressDao: ReadingProgressDao,
    private val settingsOverrideDao: ReaderSettingsOverrideDao,
    private val bookmarkDao: BookmarkDao,
    private val readingHistoryDao: ReadingHistoryDao,
    private val pinnedReferenceDao: PinnedReferenceDao,
    private val textHighlightDao: TextHighlightDao,
    private val coverCacheManager: CoverCacheManager,
    private val engineFactory: ReaderEngineFactory,
    val volumeKeyController: VolumeKeyNavigationController,
) : ViewModel() {

    private val persistenceFlushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val filenameParser = SmartFilenameParser()

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    val ttsController = ReaderTtsController(
        appContext = appContext,
        scope = viewModelScope,
        engineProvider = { _uiState.value.engine },
        currentPageProvider = { _uiState.value.currentPage },
        totalPagesProvider = { _uiState.value.totalPages },
        onAdvanceReaderPage = { nextPage -> onPageChanged(nextPage, fromTts = true) },
        onFeedbackMessage = { msg -> _uiState.update { it.copy(snackbarMessage = msg) } },
    )

    private val pageSaveSignal = MutableStateFlow<Pair<Int, Int>?>(null)

    private var activeItemId: Long? = null
    private var activeExternalUri: Uri? = null
    private var activeExternalMimeType: String? = null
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
        val extUri = activeExternalUri
        if (extUri != null) {
            activeEngine = null
            openExternalDocument(uri = extUri, mimeType = activeExternalMimeType, forceReload = true)
            return
        }
        val id = activeItemId ?: return
        activeEngine = null
        openDocument(itemId = id, initialPageOverride = lastInitialPageOverride, forceReload = true)
    }

    /**
     * Opens an external `content://` or `file://` URI launched via Android's "Open with Grimorio"
     * directly through `contentResolver.openFileDescriptor(uri, "r")` without requiring the file
     * to live inside the configured SAF root folder or Room database.
     */
    fun openExternalDocument(uri: Uri, mimeType: String?, forceReload: Boolean = false) {
        if (!forceReload && activeExternalUri == uri && activeEngine != null) return
        activeItemId = null
        activeExternalUri = uri
        activeExternalMimeType = mimeType
        lastInitialPageOverride = 0

        observersJob?.cancel()
        ttsController.stop()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    isExternalDocument = true,
                    nextVolume = null,
                    highlights = emptyList(),
                )
            }

            withContext(Dispatchers.IO) {
                activeEngine?.close()
                activeEngine = null
            }

            val resolvedMeta = withContext(Dispatchers.IO) {
                resolveExternalMeta(uri, mimeType)
            }

            val detectedFormat = resolvedMeta.format
            if (detectedFormat == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isExternalDocument = true,
                        errorMessage = "Formato file non supportato. Grimorio apre file CBZ, CBR, CB7, ZIP, PDF, EPUB, MOBI e AZW3.",
                    )
                }
                return@launch
            }

            val parsed = filenameParser.parse(
                fileName = resolvedMeta.displayName,
                folderPath = "",
                format = detectedFormat,
            )
            val category = parsed.suggestedCategory
                ?: filenameParser.inferCategory(resolvedMeta.displayName, "", detectedFormat)

            val syntheticItem = LibraryItem(
                id = EXTERNAL_SYNTHETIC_ITEM_ID,
                uri = uri.toString(),
                partialHash = "",
                fileName = resolvedMeta.displayName,
                fileSize = resolvedMeta.fileSize,
                lastModified = System.currentTimeMillis(),
                format = detectedFormat,
                folderPath = "",
                title = parsed.title.ifBlank { resolvedMeta.displayName },
                author = parsed.author,
                seriesName = parsed.seriesName,
                volumeNumber = parsed.volumeNumber,
                category = category,
                coverCachePath = null,
                isUserEdited = false,
                hasError = false,
                progress = null,
            )

            val engineResult = runCatching {
                val created = engineFactory.createForFormat(detectedFormat)
                created.open(uri)
                created
            }

            engineResult.onFailure { error ->
                val userFriendlyError = when (error) {
                    is SecurityException ->
                        "Impossibile leggere il file esterno: permesso temporaneo negato dal file manager."
                    is FileNotFoundException ->
                        "Il file selezionato non è più disponibile."
                    is IOException ->
                        error.localizedMessage ?: "File illeggibile o corrotto durante l'apertura."
                    else ->
                        error.localizedMessage ?: "Impossibile aprire il documento (${error.javaClass.simpleName})."
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isExternalDocument = true,
                        item = syntheticItem,
                        errorMessage = userFriendlyError,
                    )
                }
                return@launch
            }

            val openedEngine = engineResult.getOrThrow()
            activeEngine = openedEngine
            val totalPages = openedEngine.getPageCount().coerceAtLeast(1)

            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = null,
                    isExternalDocument = true,
                    item = syntheticItem,
                    engine = openedEngine,
                    documentKey = "ext_${uri.hashCode()}_${System.nanoTime()}",
                    currentPage = 0,
                    totalPages = totalPages,
                    readingDirection = syntheticItem.category.defaultReadingDirection(),
                    bookmarkedPages = emptySet(),
                    pinnedReferences = emptyList(),
                    highlights = emptyList(),
                    nextVolume = null,
                    isFolderLevelOverride = false,
                )
            }
        }
    }

    private data class ExternalDocumentMeta(
        val displayName: String,
        val fileSize: Long,
        val format: BookFormat?,
    )

    private fun resolveExternalMeta(uri: Uri, intentMimeType: String?): ExternalDocumentMeta {
        var displayName = ""
        var fileSize = 0L

        runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx).orEmpty().trim()
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        fileSize = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }
        }

        val lastSegment = uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.substringAfterLast(':')
            ?.trim()
            .orEmpty()
        if (displayName.isBlank()) {
            displayName = lastSegment.ifBlank { "Documento esterno" }
        }

        val resolverMime = runCatching { appContext.contentResolver.getType(uri) }.getOrNull()
        val formatByExt = BookFormat.fromFileName(displayName)
            ?: BookFormat.fromFileName(lastSegment)
        val formatByMime = BookFormat.fromExplicitMimeType(intentMimeType)
            ?: BookFormat.fromExplicitMimeType(resolverMime)
            ?: BookFormat.fromMimeType(intentMimeType)
            ?: BookFormat.fromMimeType(resolverMime)

        val sniffedFormat = if (formatByExt != null && formatByExt != BookFormat.ZIP) {
            formatByExt
        } else {
            sniffFormatFromMagicBytes(uri) ?: formatByExt ?: formatByMime
        }

        return ExternalDocumentMeta(
            displayName = displayName,
            fileSize = fileSize,
            format = sniffedFormat,
        )
    }

    private fun sniffFormatFromMagicBytes(uri: Uri): BookFormat? = runCatching {
        SeekableSafDescriptor.open(appContext, uri).use { saf ->
            val header = ByteArray(68)
            val bytesRead = android.os.ParcelFileDescriptor.dup(saf.pfd.fileDescriptor).use { dup ->
                runCatching { android.system.Os.lseek(dup.fileDescriptor, 0L, android.system.OsConstants.SEEK_SET) }
                android.os.ParcelFileDescriptor.AutoCloseInputStream(dup).use { it.read(header) }
            }
            if (bytesRead < 4) return@use null

            // %PDF-
            if (header[0] == 0x25.toByte() && header[1] == 0x50.toByte() &&
                header[2] == 0x44.toByte() && header[3] == 0x46.toByte()
            ) {
                return@use BookFormat.PDF
            }

            // Rar!\x1A\x07 (both RAR4 and RAR5)
            if (bytesRead >= 6 &&
                header[0] == 0x52.toByte() && header[1] == 0x61.toByte() &&
                header[2] == 0x72.toByte() && header[3] == 0x21.toByte() &&
                header[4] == 0x1A.toByte() && header[5] == 0x07.toByte()
            ) {
                return@use BookFormat.CBR
            }

            // 7z\xBC\xAF\x27\x1C (7-Zip / CB7)
            if (bytesRead >= 6 &&
                header[0] == 0x37.toByte() && header[1] == 0x7A.toByte() &&
                header[2] == 0xBC.toByte() && header[3] == 0xAF.toByte() &&
                header[4] == 0x27.toByte() && header[5] == 0x1C.toByte()
            ) {
                return@use BookFormat.CB7
            }

            // PalmDB MOBI / AZW3 ("BOOKMOBI" or "TEXtREAd" at offset 60..67)
            if (bytesRead >= 68 && MobiAzw3Parser.hasMobiMagic(header)) {
                return@use BookFormat.MOBI
            }

            // PK\x03\x04 (ZIP -> distinguish EPUB vs CBZ)
            if (header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()) {
                val isEpub = android.os.ParcelFileDescriptor.dup(saf.pfd.fileDescriptor).use { dup ->
                    runCatching { android.system.Os.lseek(dup.fileDescriptor, 0L, android.system.OsConstants.SEEK_SET) }
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(dup).use { raw ->
                        ZipInputStream(raw).use { zis ->
                            var foundEpub = false
                            var inspected = 0
                            while (inspected < 12) {
                                val entry = zis.nextEntry ?: break
                                inspected++
                                val name = entry.name.lowercase()
                                if (name == "meta-inf/container.xml" || name.endsWith(".opf")) {
                                    foundEpub = true
                                    break
                                }
                                if (name == "mimetype") {
                                    val content = zis.readBytes().toString(Charsets.UTF_8)
                                    if (content.contains("application/epub+zip", ignoreCase = true)) {
                                        foundEpub = true
                                        break
                                    }
                                }
                            }
                            foundEpub
                        }
                    }
                }
                return@use if (isEpub) BookFormat.EPUB else BookFormat.CBZ
            }
            null
        }
    }.getOrNull()

    fun openDocument(itemId: Long, initialPageOverride: Int?, forceReload: Boolean = false) {
        if (!forceReload && activeItemId == itemId && activeEngine != null) return
        activeItemId = itemId
        activeExternalUri = null
        activeExternalMimeType = null
        lastInitialPageOverride = initialPageOverride

        observersJob?.cancel()
        ttsController.stop()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    isExternalDocument = false,
                    nextVolume = null,
                    highlights = emptyList(),
                )
            }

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

            val resolvedNextVolume = withContext(Dispatchers.IO) {
                runCatching {
                    val siblings = libraryDao.getItemsWithProgressInFolder(domainItem.folderPath)
                        .map { it.toDomain() }
                    NextVolumeResolver.resolveNextVolume(current = domainItem, folderSiblings = siblings)
                }.getOrNull()
            }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    item = domainItem,
                    engine = openedEngine,
                    documentKey = "${domainItem.id}_${domainItem.lastModified}",
                    currentPage = startPage,
                    totalPages = totalPages,
                    readingDirection = domainItem.category.defaultReadingDirection(),
                    nextVolume = resolvedNextVolume,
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
                textHighlightDao.observeHighlightsForItem(item.id).collectLatest { savedHighlights ->
                    _uiState.update { it.copy(highlights = savedHighlights) }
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

    fun onPageChanged(newPage: Int, fromTts: Boolean = false) {
        val state = _uiState.value
        val total = state.totalPages
        if (total <= 0) return
        val clamped = newPage.coerceIn(0, total - 1)
        val changed = state.currentPage != clamped
        if (changed) {
            _uiState.update { it.copy(currentPage = clamped) }
            if (!fromTts) {
                ttsController.onUserTurnedPageManually(clamped)
            }
        }
        if (state.isExternalDocument || activeItemId == null) return
        pageSaveSignal.value = clamped to total
        if (sessionStartMs == null) beginSession(clamped)
        sessionPages += clamped
        sessionLastPage = clamped
    }

    private fun beginSession(page: Int) {
        if (_uiState.value.isExternalDocument || activeItemId == null) return
        sessionStartMs = System.currentTimeMillis()
        sessionPages.clear()
        sessionPages += page
        sessionLastPage = page
    }

    fun onReaderResumed() {
        val state = _uiState.value
        if (sessionStartMs == null && !state.isExternalDocument && activeItemId != null && state.item != null) {
            beginSession(state.currentPage)
        }
    }

    private fun endSession(itemId: Long) {
        if (itemId <= 0L) return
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
        if (state.isExternalDocument) return
        val item = state.item ?: return
        if (item.id <= 0L) return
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
        if (state.isExternalDocument) return
        val item = state.item ?: return
        if (item.id <= 0L) return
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
        if (_uiState.value.isExternalDocument) return
        val item = _uiState.value.item ?: return
        if (item.id <= 0L) return
        viewModelScope.launch { pinnedReferenceDao.unpin(item.id, pageIndex) }
    }

    fun saveTextHighlight(
        pageIndex: Int,
        selectedText: String,
        startOffset: Int,
        endOffset: Int,
    ) {
        val state = _uiState.value
        val trimmed = selectedText.trim()
        if (trimmed.isEmpty()) return
        if (state.isExternalDocument) {
            _uiState.update { it.copy(snackbarMessage = "Aggiungi il file alla libreria per salvare evidenziazioni permanenti") }
            return
        }
        val item = state.item ?: return
        if (item.id <= 0L) return

        viewModelScope.launch {
            textHighlightDao.insertHighlight(
                TextHighlightEntity(
                    itemId = item.id,
                    pageIndex = pageIndex,
                    selectedText = selectedText,
                    startOffset = startOffset,
                    endOffset = endOffset,
                    createdAt = System.currentTimeMillis(),
                ),
            )
            _uiState.update { it.copy(snackbarMessage = "Testo evidenziato a pagina ${pageIndex + 1}") }
        }
    }

    fun deleteTextHighlight(highlightId: Long) {
        if (_uiState.value.isExternalDocument) return
        viewModelScope.launch {
            textHighlightDao.deleteHighlightById(highlightId)
            _uiState.update { it.copy(snackbarMessage = "Evidenziazione rimossa") }
        }
    }

    fun showFeedbackMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun releaseTts() {
        ttsController.shutdown()
    }

    fun toggleHudVisibility() {
        _uiState.update { state ->
            if (state.isFullScreen) {
                state
            } else {
                state.copy(isHudVisible = !state.isHudVisible)
            }
        }
    }

    fun setHudVisibility(visible: Boolean) {
        _uiState.update { state ->
            if (visible) {
                state.copy(isHudVisible = true, isFullScreen = false)
            } else {
                state.copy(isHudVisible = false)
            }
        }
    }

    fun enterFullScreen() {
        _uiState.update {
            it.copy(
                isFullScreen = true,
                isHudVisible = false,
            )
        }
    }

    fun exitFullScreen() {
        _uiState.update {
            it.copy(
                isFullScreen = false,
                isHudVisible = true,
            )
        }
    }

    fun toggleBookmarkOnCurrentPage() {
        val state = _uiState.value
        if (state.isExternalDocument) return
        val item = state.item ?: return
        if (item.id <= 0L) return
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
        if (state.isExternalDocument) return
        val item = state.item ?: return
        if (item.id <= 0L) return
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
        val state = _uiState.value
        if (state.isExternalDocument) {
            _uiState.update {
                it.copy(
                    readingDirection = readingDirection,
                    scaleType = scaleType,
                    autoCrop = autoCrop,
                    keepScreenOn = keepScreenOn,
                )
            }
            return
        }
        val item = state.item ?: return
        if (item.id <= 0L) return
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
        val itemId = activeItemId?.takeIf { it > 0L } ?: return
        persistProgressForItem(itemId = itemId, page = page, total = total)
    }

    private suspend fun persistProgressForItem(itemId: Long, page: Int, total: Int) {
        if (itemId <= 0L || total <= 0) return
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
        ttsController.shutdown()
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
        private const val EXTERNAL_SYNTHETIC_ITEM_ID = -1L
    }
}
