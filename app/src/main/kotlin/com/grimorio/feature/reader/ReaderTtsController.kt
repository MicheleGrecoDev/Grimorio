package com.grimorio.feature.reader

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.grimorio.app.ui.components.GrimorioCircleIconButton
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.app.ui.theme.GrimorioShapes
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.engine.api.ReaderEngine
import com.grimorio.engine.api.TextCapableReaderEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class TtsSleepTimerOption(
    val label: String,
    val durationMinutes: Int?,
) {
    OFF("Off", null),
    MIN_15("15 min", 15),
    MIN_30("30 min", 30),
    MIN_45("45 min", 45),
    MIN_60("60 min", 60),
    END_OF_PAGE("Fine capitolo/pagina", null),
}

@Immutable
data class ReaderTtsUiState(
    val isPanelVisible: Boolean = false,
    val isInitializing: Boolean = false,
    val isPlaying: Boolean = false,
    val speed: Float = 1.0f,
    val currentParagraphIndex: Int = 0,
    val totalParagraphsOnPage: Int = 0,
    val currentParagraphPreview: String = "",
    val sleepTimer: TtsSleepTimerOption = TtsSleepTimerOption.OFF,
    val sleepRemainingSeconds: Long? = null,
    val errorMessage: String? = null,
)

/**
 * 100% offline Text-To-Speech controller powered by Android's native [TextToSpeech] engine.
 *
 * Features:
 * - Zero APK size overhead and zero network traffic.
 * - Full [AudioFocusRequest] management (pauses on phone calls/notifications, abandons focus on pause/stop).
 * - Paragraph-by-paragraph and automatic page-by-page progression.
 * - Speed control (`0.75x`, `1.0x`, `1.25x`, `1.5x`, `2.0x`).
 * - Sleep Timer (`15 min`, `30 min`, `45 min`, `60 min`, `Fine capitolo/pagina`).
 * - Deterministic `stop()` + `shutdown()` release on reader close.
 */
class ReaderTtsController(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val engineProvider: () -> ReaderEngine?,
    private val currentPageProvider: () -> Int,
    private val totalPagesProvider: () -> Int,
    private val onAdvanceReaderPage: (Int) -> Unit,
    private val onFeedbackMessage: (String) -> Unit,
) {
    private val _state = MutableStateFlow(ReaderTtsUiState())
    val state: StateFlow<ReaderTtsUiState> = _state.asStateFlow()

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var resumeOnAudioFocusGain: Boolean = false

    private var tts: TextToSpeech? = null
    private var isTtsReady: Boolean = false
    private var pendingPlayAfterInit: Boolean = false
    @Volatile
    private var isShutDown: Boolean = false

    private var loadedPageIndex: Int = -1
    private var loadedParagraphs: List<String> = emptyList()
    private val utteranceSeq = AtomicLong(0L)
    private var speakJob: Job? = null
    private var sleepTimerJob: Job? = null

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnAudioFocusGain = false
                scope.launch(Dispatchers.Main) { pauseInternal(abandonFocus = true) }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            -> {
                if (_state.value.isPlaying) {
                    resumeOnAudioFocusGain = true
                    scope.launch(Dispatchers.Main) { pauseInternal(abandonFocus = false) }
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (resumeOnAudioFocusGain) {
                    resumeOnAudioFocusGain = false
                    scope.launch(Dispatchers.Main) { play() }
                }
            }
        }
    }

    fun openOrTogglePanel() {
        val nextVisible = !_state.value.isPanelVisible
        if (nextVisible) {
            _state.update { it.copy(isPanelVisible = true, errorMessage = null) }
            ensureEngineInitialized()
            scope.launch { preloadPageParagraphs(currentPageProvider()) }
        } else {
            stop()
            _state.update { it.copy(isPanelVisible = false) }
        }
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) {
            pause()
        } else {
            play()
        }
    }

    fun play() {
        _state.update { it.copy(isPanelVisible = true, errorMessage = null) }
        if (!isTtsReady || tts == null) {
            pendingPlayAfterInit = true
            ensureEngineInitialized()
            return
        }
        speakFromPage(pageIndex = currentPageProvider(), paragraphIndex = _state.value.currentParagraphIndex.coerceAtLeast(0))
    }

    fun pause() {
        resumeOnAudioFocusGain = false
        pauseInternal(abandonFocus = true)
    }

    private fun pauseInternal(abandonFocus: Boolean) {
        speakJob?.cancel()
        utteranceSeq.incrementAndGet()
        runCatching { tts?.stop() }
        if (abandonFocus) abandonAudioFocus()
        _state.update { it.copy(isPlaying = false) }
    }

    fun stop() {
        resumeOnAudioFocusGain = false
        pendingPlayAfterInit = false
        speakJob?.cancel()
        cancelSleepTimer()
        utteranceSeq.incrementAndGet()
        runCatching { tts?.stop() }
        abandonAudioFocus()
        loadedPageIndex = -1
        loadedParagraphs = emptyList()
        _state.update {
            it.copy(
                isPlaying = false,
                currentParagraphIndex = 0,
                currentParagraphPreview = "",
            )
        }
    }

    fun nextParagraphOrPage() {
        val page = currentPageProvider()
        val wasPlaying = _state.value.isPlaying
        scope.launch {
            val blocks = loadBlocksForPage(page)
            val nextIdx = _state.value.currentParagraphIndex + 1
            if (nextIdx < blocks.size) {
                if (wasPlaying) {
                    speakFromPage(page, nextIdx)
                } else {
                    _state.update {
                        it.copy(
                            currentParagraphIndex = nextIdx,
                            totalParagraphsOnPage = blocks.size,
                            currentParagraphPreview = blocks[nextIdx],
                        )
                    }
                }
            } else {
                val total = totalPagesProvider()
                if (page + 1 < total) {
                    onAdvanceReaderPage(page + 1)
                    if (wasPlaying) {
                        speakFromPage(page + 1, 0)
                    } else {
                        preloadPageParagraphs(page + 1)
                    }
                }
            }
        }
    }

    fun previousParagraphOrPage() {
        val page = currentPageProvider()
        val wasPlaying = _state.value.isPlaying
        val prevIdx = _state.value.currentParagraphIndex - 1
        if (prevIdx >= 0) {
            if (wasPlaying) {
                speakFromPage(page, prevIdx)
            } else {
                val preview = loadedParagraphs.getOrNull(prevIdx).orEmpty()
                _state.update {
                    it.copy(
                        currentParagraphIndex = prevIdx,
                        currentParagraphPreview = preview,
                    )
                }
            }
        } else if (page > 0) {
            onAdvanceReaderPage(page - 1)
            if (wasPlaying) {
                speakFromPage(page - 1, 0)
            } else {
                scope.launch { preloadPageParagraphs(page - 1) }
            }
        }
    }

    fun setSpeed(newSpeed: Float) {
        val clamped = newSpeed.coerceIn(0.5f, 2.5f)
        _state.update { it.copy(speed = clamped) }
        runCatching { tts?.setSpeechRate(clamped) }
        if (_state.value.isPlaying) {
            speakFromPage(currentPageProvider(), _state.value.currentParagraphIndex)
        }
    }

    fun setSleepTimer(option: TtsSleepTimerOption) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        val mins = option.durationMinutes
        if (mins == null) {
            _state.update { it.copy(sleepTimer = option, sleepRemainingSeconds = null) }
            return
        }
        val totalSeconds = mins * 60L
        _state.update { it.copy(sleepTimer = option, sleepRemainingSeconds = totalSeconds) }
        sleepTimerJob = scope.launch {
            var remaining = totalSeconds
            while (remaining > 0L) {
                delay(1000L)
                remaining--
                _state.update { it.copy(sleepRemainingSeconds = remaining) }
            }
            withContext(Dispatchers.Main) {
                pauseInternal(abandonFocus = true)
                _state.update { it.copy(sleepTimer = TtsSleepTimerOption.OFF, sleepRemainingSeconds = null) }
                onFeedbackMessage("Sleep Timer concluso: lettura vocale in pausa")
            }
        }
    }

    fun onUserTurnedPageManually(newPage: Int) {
        if (!_state.value.isPanelVisible) return
        if (newPage == loadedPageIndex) return
        if (_state.value.isPlaying) {
            speakFromPage(newPage, 0)
        } else {
            scope.launch { preloadPageParagraphs(newPage) }
        }
    }

    fun shutdown() {
        isShutDown = true
        speakJob?.cancel()
        cancelSleepTimer()
        utteranceSeq.incrementAndGet()
        abandonAudioFocus()
        val instance = tts
        tts = null
        isTtsReady = false
        pendingPlayAfterInit = false
        if (instance != null) {
            runCatching { instance.stop() }
            runCatching { instance.shutdown() }
        }
        _state.value = ReaderTtsUiState()
    }

    private fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _state.update { it.copy(sleepTimer = TtsSleepTimerOption.OFF, sleepRemainingSeconds = null) }
    }

    private fun ensureEngineInitialized() {
        if (isShutDown || tts != null || _state.value.isInitializing) return
        _state.update { it.copy(isInitializing = true, errorMessage = null) }
        tts = TextToSpeech(appContext) { status ->
            if (isShutDown) return@TextToSpeech
            if (status == TextToSpeech.SUCCESS) {
                val activeTts = tts
                if (activeTts != null) {
                    val defaultLocale = Locale.getDefault()
                    val langRes = activeTts.setLanguage(defaultLocale)
                    if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                        activeTts.setLanguage(Locale.ITALIAN)
                    }
                    activeTts.setSpeechRate(_state.value.speed)
                    activeTts.setOnUtteranceProgressListener(
                        object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) = Unit

                            override fun onDone(utteranceId: String?) {
                                handleUtteranceCompleted(utteranceId)
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                handleUtteranceError(utteranceId)
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                handleUtteranceError(utteranceId)
                            }
                        },
                    )
                    isTtsReady = true
                    _state.update { it.copy(isInitializing = false, errorMessage = null) }
                    if (pendingPlayAfterInit) {
                        pendingPlayAfterInit = false
                        scope.launch(Dispatchers.Main) { play() }
                    }
                }
            } else {
                isTtsReady = false
                pendingPlayAfterInit = false
                _state.update {
                    it.copy(
                        isInitializing = false,
                        isPlaying = false,
                        errorMessage = "Motore sintesi vocale offline non disponibile su questo dispositivo.",
                    )
                }
            }
        }
    }

    private suspend fun preloadPageParagraphs(pageIndex: Int) {
        val blocks = loadBlocksForPage(pageIndex)
        _state.update {
            it.copy(
                currentParagraphIndex = 0,
                totalParagraphsOnPage = blocks.size,
                currentParagraphPreview = blocks.firstOrNull().orEmpty(),
            )
        }
    }

    private suspend fun loadBlocksForPage(pageIndex: Int): List<String> {
        if (pageIndex == loadedPageIndex && loadedParagraphs.isNotEmpty()) {
            return loadedParagraphs
        }
        val textEngine = engineProvider() as? TextCapableReaderEngine ?: return emptyList()
        val rawBlocks = runCatching { textEngine.extractPageTextBlocks(pageIndex) }.getOrDefault(emptyList())
        // Split any extra-long block below TextToSpeech.getMaxSpeechInputLength() (~4000 chars)
        val safeBlocks = ArrayList<String>(rawBlocks.size)
        for (block in rawBlocks) {
            if (block.length <= 1800) {
                safeBlocks.add(block)
            } else {
                var cursor = 0
                while (cursor < block.length) {
                    val end = minOf(cursor + 1800, block.length)
                    val breakIdx = if (end < block.length) {
                        block.lastIndexOf('.', end).takeIf { it > cursor + 300 }
                            ?: block.lastIndexOf(' ', end).takeIf { it > cursor + 300 }
                            ?: end
                    } else {
                        end
                    }
                    val piece = block.substring(cursor, (breakIdx + 1).coerceAtMost(block.length)).trim()
                    if (piece.isNotEmpty()) safeBlocks.add(piece)
                    cursor = breakIdx + 1
                }
            }
        }
        loadedPageIndex = pageIndex
        loadedParagraphs = safeBlocks
        return safeBlocks
    }

    private fun speakFromPage(pageIndex: Int, paragraphIndex: Int) {
        speakJob?.cancel()
        speakJob = scope.launch {
            val totalPages = totalPagesProvider()
            var targetPage = pageIndex.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
            var blocks = loadBlocksForPage(targetPage)
            var targetParagraph = paragraphIndex.coerceAtLeast(0)

            // Skip illustration-only pages without text when advancing
            var skippedPages = 0
            while (blocks.isEmpty() && targetPage + 1 < totalPages && skippedPages < 8) {
                targetPage++
                skippedPages++
                targetParagraph = 0
                blocks = loadBlocksForPage(targetPage)
            }

            if (blocks.isEmpty()) {
                withContext(Dispatchers.Main) {
                    abandonAudioFocus()
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            totalParagraphsOnPage = 0,
                            currentParagraphPreview = "",
                            errorMessage = "Nessun testo leggibile trovato in questa pagina.",
                        )
                    }
                }
                return@launch
            }

            if (targetPage != currentPageProvider()) {
                withContext(Dispatchers.Main) {
                    onAdvanceReaderPage(targetPage)
                }
            }

            val clampedIdx = targetParagraph.coerceIn(0, blocks.lastIndex)
            val textToSpeak = blocks[clampedIdx]

            withContext(Dispatchers.Main) {
                if (!requestAudioFocus()) {
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            errorMessage = "Audio occupato da un'altra applicazione.",
                        )
                    }
                    return@withContext
                }
                val activeTts = tts ?: return@withContext
                activeTts.setSpeechRate(_state.value.speed)
                val seq = utteranceSeq.incrementAndGet()
                val uttId = "utt_${seq}_${targetPage}_$clampedIdx"
                _state.update {
                    it.copy(
                        isPlaying = true,
                        errorMessage = null,
                        currentParagraphIndex = clampedIdx,
                        totalParagraphsOnPage = blocks.size,
                        currentParagraphPreview = textToSpeak,
                    )
                }
                activeTts.speak(textToSpeak, TextToSpeech.QUEUE_FLUSH, Bundle.EMPTY, uttId)
            }
        }
    }

    private fun handleUtteranceCompleted(utteranceId: String?) {
        val parts = utteranceId?.split('_') ?: return
        if (parts.size < 4) return
        val seq = parts[1].toLongOrNull() ?: return
        if (seq != utteranceSeq.get()) return
        val spokenPage = parts[2].toIntOrNull() ?: return
        val spokenParagraph = parts[3].toIntOrNull() ?: return

        scope.launch {
            val blocks = loadBlocksForPage(spokenPage)
            if (spokenParagraph + 1 < blocks.size) {
                speakFromPage(spokenPage, spokenParagraph + 1)
            } else {
                // Reached end of page / chapter section
                if (_state.value.sleepTimer == TtsSleepTimerOption.END_OF_PAGE) {
                    withContext(Dispatchers.Main) {
                        pauseInternal(abandonFocus = true)
                        _state.update { it.copy(sleepTimer = TtsSleepTimerOption.OFF, sleepRemainingSeconds = null) }
                        onFeedbackMessage("Sleep Timer: lettura fermata a fine pagina")
                    }
                    return@launch
                }

                val total = totalPagesProvider()
                if (spokenPage + 1 < total) {
                    withContext(Dispatchers.Main) {
                        onAdvanceReaderPage(spokenPage + 1)
                    }
                    speakFromPage(spokenPage + 1, 0)
                } else {
                    withContext(Dispatchers.Main) {
                        pauseInternal(abandonFocus = true)
                        onFeedbackMessage("Lettura vocale completata")
                    }
                }
            }
        }
    }

    private fun handleUtteranceError(utteranceId: String?) {
        val parts = utteranceId?.split('_') ?: return
        val seq = parts.getOrNull(1)?.toLongOrNull() ?: return
        if (seq != utteranceSeq.get()) return
        scope.launch(Dispatchers.Main) {
            abandonAudioFocus()
            _state.update {
                it.copy(
                    isPlaying = false,
                    errorMessage = "Errore durante la riproduzione vocale offline.",
                )
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return true
        val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener(focusChangeListener)
            .build()
            .also { audioFocusRequest = it }

        val res = am.requestAudioFocus(req)
        return res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        val req = audioFocusRequest ?: return
        runCatching { am.abandonAudioFocusRequest(req) }
    }

    companion object {
        val AVAILABLE_SPEEDS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    }
}

/**
 * Compact Material 3 Expressive floating TTS control card for EPUB, PDF, MOBI, and AZW3.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderTtsControlBar(
    ttsState: ReaderTtsUiState,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    onPreviousParagraph: () -> Unit,
    onNextParagraph: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectSleepTimer: (TtsSleepTimerOption) -> Unit,
    onClosePanel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val highContrast = LocalUserPreferences.current.highContrast
    var showTimerOptions by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (highContrast) {
                MaterialTheme.colorScheme.outline
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
            },
        ),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Header row: Paragraph progress + Sleep Timer toggle + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val parLabel = if (ttsState.totalParagraphsOnPage > 0) {
                        "Ascolta (TTS) · Paragrafo ${ttsState.currentParagraphIndex + 1}/${ttsState.totalParagraphsOnPage}"
                    } else {
                        "Ascolta (TTS Offline)"
                    }
                    Text(
                        text = parLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = ttsState.errorMessage
                        ?: ttsState.currentParagraphPreview.takeIf { it.isNotBlank() }
                        ?: "Premi Play per avviare la lettura ad alta voce"
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ttsState.errorMessage != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Sleep Timer Pill
                val timerActive = ttsState.sleepTimer != TtsSleepTimerOption.OFF
                Surface(
                    onClick = { showTimerOptions = !showTimerOptions },
                    shape = GrimorioShapes.Pill,
                    color = if (timerActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
                    contentColor = if (timerActive) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = GrimorioIcons.Timer,
                            contentDescription = "Sleep Timer",
                            modifier = Modifier.size(15.dp),
                        )
                        val timerText = when {
                            ttsState.sleepRemainingSeconds != null -> {
                                val mins = ttsState.sleepRemainingSeconds / 60
                                val secs = ttsState.sleepRemainingSeconds % 60
                                String.format(Locale.ITALY, "%d:%02d", mins, secs)
                            }
                            ttsState.sleepTimer == TtsSleepTimerOption.END_OF_PAGE -> "Fine pag."
                            else -> "Timer"
                        }
                        Text(
                            text = timerText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                IconButton(
                    onClick = onClosePanel,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = GrimorioIcons.Close,
                        contentDescription = "Chiudi barra TTS",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Transport controls: Prev | Play/Pause | Stop | Next
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GrimorioCircleIconButton(
                    icon = GrimorioIcons.SkipPrevious,
                    contentDescription = "Paragrafo precedente",
                    size = 40.dp,
                    onClick = onPreviousParagraph,
                )

                Surface(
                    onClick = onPlayPause,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(48.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        if (ttsState.isInitializing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Icon(
                                imageVector = if (ttsState.isPlaying) GrimorioIcons.Pause else GrimorioIcons.PlayArrow,
                                contentDescription = if (ttsState.isPlaying) "Pausa" else "Riproduci",
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }

                GrimorioCircleIconButton(
                    icon = GrimorioIcons.Stop,
                    contentDescription = "Stop",
                    size = 40.dp,
                    onClick = onStop,
                )

                GrimorioCircleIconButton(
                    icon = GrimorioIcons.SkipNext,
                    contentDescription = "Paragrafo successivo",
                    size = 40.dp,
                    onClick = onNextParagraph,
                )
            }

            // Speed chips (0.75x, 1.0x, 1.25x, 1.5x, 2.0x)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ReaderTtsController.AVAILABLE_SPEEDS.forEach { spd ->
                    val selected = kotlin.math.abs(ttsState.speed - spd) < 0.02f
                    val speedLabel = if (spd == 1.0f || spd == 2.0f) {
                        String.format(Locale.US, "%.1fx", spd)
                    } else {
                        "${spd}x"
                    }
                    Surface(
                        onClick = { onSelectSpeed(spd) },
                        shape = CircleShape,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        contentColor = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    ) {
                        Text(
                            text = speedLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // Expandable Sleep Timer chips (Off, 15 min, 30 min, 45 min, 60 min, Fine capitolo/pagina)
            if (showTimerOptions) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TtsSleepTimerOption.entries.forEach { opt ->
                        val selected = ttsState.sleepTimer == opt
                        Surface(
                            onClick = {
                                onSelectSleepTimer(opt)
                                showTimerOptions = false
                            },
                            shape = CircleShape,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            contentColor = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        ) {
                            Text(
                                text = opt.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
