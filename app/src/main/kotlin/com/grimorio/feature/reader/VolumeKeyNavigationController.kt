package com.grimorio.feature.reader

import android.view.KeyEvent
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

enum class VolumePageAction {
    NEXT_PAGE,
    PREVIOUS_PAGE,
}

/**
 * Coordina i tasti volume hardware tra `MainActivity.onKeyDown` e il reader attivo.
 * Intercetta i tasti solo mentre il reader è aperto E l'opzione è attiva nelle impostazioni.
 */
class VolumeKeyNavigationController {

    @Volatile
    var isReaderActive: Boolean = false

    /** Impostazione utente: navigazione con tasti volume. */
    @Volatile
    var keysEnabled: Boolean = true

    /** Impostazione utente: scambia le direzioni dei due tasti. */
    @Volatile
    var invertKeys: Boolean = false

    private val _events = MutableSharedFlow<VolumePageAction>(
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<VolumePageAction> = _events.asSharedFlow()

    fun dispatchKeyDown(keyCode: Int): Boolean {
        if (!isReaderActive || !keysEnabled) return false
        val volumeDownIsNext = !invertKeys
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                _events.tryEmit(if (volumeDownIsNext) VolumePageAction.NEXT_PAGE else VolumePageAction.PREVIOUS_PAGE)
                true
            }
            KeyEvent.KEYCODE_VOLUME_UP -> {
                _events.tryEmit(if (volumeDownIsNext) VolumePageAction.PREVIOUS_PAGE else VolumePageAction.NEXT_PAGE)
                true
            }
            else -> false
        }
    }
}
