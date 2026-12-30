package com.grimorio.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grimorio.core.preferences.UserPreferencesRepository
import com.grimorio.core.storage.preferences.LibraryPreferencesRepository
import com.grimorio.core.storage.sync.LibrarySyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface AppStartupState {
    data object Loading : AppStartupState
    data class Ready(val startOnLibrary: Boolean) : AppStartupState
}

class MainViewModel(
    private val preferencesRepository: LibraryPreferencesRepository,
    private val syncScheduler: LibrarySyncScheduler,
    private val userPreferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private val _startupState = MutableStateFlow<AppStartupState>(AppStartupState.Loading)
    val startupState: StateFlow<AppStartupState> = _startupState.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            // Tutto l'I/O iniziale (DataStore + SAF URI check) gira fuori dal Main Thread
            val loadedPrefs = userPreferencesRepository.awaitLoaded()
            val savedTreeUri = preferencesRepository.libraryTreeUriFlow.first()
            val hasLibrary = !savedTreeUri.isNullOrBlank()
            if (hasLibrary && loadedPrefs.autoScanOnStartup) {
                syncScheduler.enqueueImmediateSync(replaceExisting = false)
            }
            _startupState.value = AppStartupState.Ready(
                startOnLibrary = loadedPrefs.hasCompletedOnboarding,
            )
        }
    }
}
