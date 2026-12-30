package com.grimorio.feature.onboarding

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grimorio.core.model.util.SafPathFormatter
import com.grimorio.core.preferences.UserPreferencesRepository
import com.grimorio.core.storage.backup.LocalBackupManager
import com.grimorio.core.storage.preferences.LibraryPreferencesRepository
import com.grimorio.core.storage.sync.LibrarySyncScheduler
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class OnboardingUiState(
    val isPersistingPermission: Boolean = false,
    val isRestoringBackup: Boolean = false,
    val selectedFolderLabel: String? = null,
    val backupSuccessMessage: String? = null,
    val errorMessage: String? = null,
)

sealed interface OnboardingEffect {
    data object NavigateToLibrary : OnboardingEffect
}

class OnboardingViewModel(
    private val preferencesRepository: LibraryPreferencesRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val syncScheduler: LibrarySyncScheduler,
    private val localBackupManager: LocalBackupManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    private val _effects = Channel<OnboardingEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    fun onFolderSelected(treeUri: Uri?) {
        if (treeUri == null) return

        viewModelScope.launch {
            _uiState.update { it.copy(isPersistingPermission = true, errorMessage = null) }
            runCatching {
                withContext(NonCancellable) {
                    preferencesRepository.persistLibraryTreeUri(treeUri)
                    syncScheduler.enqueueImmediateSync(treeUri = treeUri, replaceExisting = true)
                }
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        isPersistingPermission = false,
                        selectedFolderLabel = SafPathFormatter.toReadableTreePath(treeUri.toString()),
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isPersistingPermission = false,
                        errorMessage = error.localizedMessage ?: "Impossibile accedere alla cartella selezionata",
                    )
                }
            }
        }
    }

    /** Marks onboarding as completed in DataStore and navigates immediately to Home. */
    fun completeOnboarding() {
        viewModelScope.launch {
            withContext(NonCancellable) {
                userPreferencesRepository.update { it.copy(hasCompletedOnboarding = true) }
            }
            _effects.send(OnboardingEffect.NavigateToLibrary)
        }
    }

    fun onBackupZipSelected(zipUri: Uri?) {
        if (zipUri == null || _uiState.value.isRestoringBackup) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(isRestoringBackup = true, errorMessage = null, backupSuccessMessage = null)
            }
            localBackupManager.importBackupFromUri(zipUri)
                .onSuccess { summary ->
                    _uiState.update {
                        it.copy(
                            isRestoringBackup = false,
                            backupSuccessMessage = "Backup ripristinato (${summary.restoredItemsCount} volumi, " +
                                "${summary.restoredProgressCount} progressi). Seleziona ora la cartella libreria per ricollegare i file.",
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isRestoringBackup = false,
                            errorMessage = err.localizedMessage ?: "Impossibile ripristinare il file di backup .zip",
                        )
                    }
                }
        }
    }
}
