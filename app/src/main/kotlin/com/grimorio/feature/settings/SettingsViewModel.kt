package com.grimorio.feature.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grimorio.core.model.util.SafPathFormatter
import com.grimorio.core.preferences.UserPreferences
import com.grimorio.core.preferences.UserPreferencesRepository
import com.grimorio.core.storage.backup.LocalBackupManager
import com.grimorio.core.storage.cover.CoverCacheManager
import com.grimorio.core.storage.preferences.LibraryPreferencesRepository
import com.grimorio.core.storage.sync.LibrarySyncScheduler
import com.grimorio.core.updater.ApkInstallAction
import com.grimorio.core.updater.AvailableUpdateInfo
import com.grimorio.core.updater.DownloadProgress
import com.grimorio.core.updater.GitHubUpdaterRepository
import com.grimorio.core.updater.UpdateCheckResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

sealed interface ApkDownloadUiState {
    data object Idle : ApkDownloadUiState
    data class Downloading(val progress: DownloadProgress) : ApkDownloadUiState
    data class AwaitingInstallPermission(val apkFile: File, val settingsIntent: Intent) : ApkDownloadUiState
    data class ReadyToInstall(val apkFile: File) : ApkDownloadUiState
    data class Error(val message: String) : ApkDownloadUiState
}

@Immutable
data class UpdaterUiState(
    val isChecking: Boolean = false,
    val isBackupBusy: Boolean = false,
    val availableUpdate: AvailableUpdateInfo? = null,
    val downloadState: ApkDownloadUiState = ApkDownloadUiState.Idle,
    val snackbarMessage: String? = null,
)

class SettingsViewModel(
    private val repository: UserPreferencesRepository,
    private val libraryPreferencesRepository: LibraryPreferencesRepository,
    private val updaterRepository: GitHubUpdaterRepository,
    private val localBackupManager: LocalBackupManager,
    private val syncScheduler: LibrarySyncScheduler,
    private val coverCacheManager: CoverCacheManager? = null,
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = repository.preferences

    private val _coverCacheSizeBytes = MutableStateFlow(0L)
    val coverCacheSizeBytes: StateFlow<Long> = _coverCacheSizeBytes.asStateFlow()

    init {
        refreshCoverCacheSize()
    }

    fun refreshCoverCacheSize() {
        val manager = coverCacheManager ?: return
        viewModelScope.launch {
            _coverCacheSizeBytes.value = runCatching { manager.computeAutoCacheSizeBytes() }.getOrDefault(0L)
        }
    }

    fun clearCoverCache() {
        val manager = coverCacheManager ?: return
        viewModelScope.launch {
            val deleted = runCatching { manager.clearAutoCoverCache() }.getOrDefault(0)
            _coverCacheSizeBytes.value = runCatching { manager.computeAutoCacheSizeBytes() }.getOrDefault(0L)
            _updaterState.update {
                it.copy(
                    snackbarMessage = if (deleted > 0) {
                        "Cache copertine svuotata ($deleted miniature rimosse)"
                    } else {
                        "La cache copertine è già vuota"
                    },
                )
            }
        }
    }

    val readableRootFolderPath: StateFlow<String> = libraryPreferencesRepository.rootFolderUriFlow
        .map { uriStr -> SafPathFormatter.toReadableTreePath(uriStr) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = "Caricamento…",
        )

    fun onRootLibraryFolderChanged(newTreeUri: Uri?) {
        if (newTreeUri == null) return
        viewModelScope.launch {
            runCatching {
                withContext(NonCancellable) {
                    libraryPreferencesRepository.persistRootFolderUri(newTreeUri)
                    syncScheduler.enqueueImmediateSync(
                        treeUri = newTreeUri,
                        replaceExisting = true,
                        clearOutsideNewRoot = true,
                    )
                }
            }.onSuccess {
                _updaterState.update {
                    it.copy(
                        snackbarMessage = "Cartella libreria aggiornata: ${SafPathFormatter.toReadableTreePath(newTreeUri.toString())}",
                    )
                }
            }.onFailure { err ->
                _updaterState.update {
                    it.copy(
                        snackbarMessage = err.localizedMessage ?: "Impossibile accedere alla nuova cartella selezionata",
                    )
                }
            }
        }
    }

    private val _updaterState = MutableStateFlow(UpdaterUiState())
    val updaterState: StateFlow<UpdaterUiState> = _updaterState.asStateFlow()

    private var downloadJob: Job? = null

    fun update(transform: (UserPreferences) -> UserPreferences) {
        viewModelScope.launch { repository.update(transform) }
    }

    fun checkForUpdates() {
        if (_updaterState.value.isChecking) return
        viewModelScope.launch {
            _updaterState.update { it.copy(isChecking = true, snackbarMessage = null) }
            when (val result = updaterRepository.checkForUpdates()) {
                is UpdateCheckResult.UpToDate -> {
                    _updaterState.update {
                        it.copy(
                            isChecking = false,
                            snackbarMessage = "Grimorio è già aggiornato (v${result.currentVersion})",
                        )
                    }
                }
                is UpdateCheckResult.UpdateAvailable -> {
                    _updaterState.update {
                        it.copy(
                            isChecking = false,
                            availableUpdate = result.info,
                            downloadState = ApkDownloadUiState.Idle,
                        )
                    }
                }
                is UpdateCheckResult.Error -> {
                    _updaterState.update {
                        it.copy(
                            isChecking = false,
                            snackbarMessage = result.userMessage,
                        )
                    }
                }
            }
        }
    }

    fun startDownload(onLaunchIntent: (Intent) -> Unit) {
        val updateInfo = _updaterState.value.availableUpdate ?: return
        if (_updaterState.value.downloadState is ApkDownloadUiState.Downloading) return

        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            _updaterState.update {
                it.copy(
                    downloadState = ApkDownloadUiState.Downloading(
                        DownloadProgress(0f, 0L, updateInfo.apkSizeBytes),
                    ),
                )
            }

            val result = updaterRepository.downloadUpdateApk(
                update = updateInfo,
                onProgress = { progress ->
                    _updaterState.update {
                        it.copy(downloadState = ApkDownloadUiState.Downloading(progress))
                    }
                },
            )

            result.onSuccess { apkFile ->
                proceedWithInstall(apkFile, onLaunchIntent)
            }.onFailure { err ->
                _updaterState.update {
                    it.copy(
                        downloadState = ApkDownloadUiState.Error(
                            err.localizedMessage ?: "Download interrotto.",
                        ),
                    )
                }
            }
        }
    }

    fun retryInstallIfPermitted(onLaunchIntent: (Intent) -> Unit, autoOnly: Boolean = false) {
        val current = _updaterState.value.downloadState
        val apkFile = when (current) {
            is ApkDownloadUiState.AwaitingInstallPermission -> current.apkFile
            is ApkDownloadUiState.ReadyToInstall -> if (autoOnly) return else current.apkFile
            else -> return
        }
        if (!apkFile.exists()) {
            _updaterState.update { it.copy(downloadState = ApkDownloadUiState.Idle) }
            return
        }

        when (val action = updaterRepository.prepareInstallAction(apkFile)) {
            is ApkInstallAction.LaunchInstaller -> {
                _updaterState.update {
                    it.copy(downloadState = ApkDownloadUiState.ReadyToInstall(apkFile))
                }
                onLaunchIntent(action.intent)
            }
            is ApkInstallAction.RequestUnknownSourcesPermission -> {
                _updaterState.update {
                    it.copy(
                        downloadState = ApkDownloadUiState.AwaitingInstallPermission(
                            apkFile = apkFile,
                            settingsIntent = action.settingsIntent,
                        ),
                    )
                }
                if (!autoOnly) {
                    onLaunchIntent(action.settingsIntent)
                }
            }
        }
    }

    private fun proceedWithInstall(apkFile: File, onLaunchIntent: (Intent) -> Unit) {
        when (val action = updaterRepository.prepareInstallAction(apkFile)) {
            is ApkInstallAction.LaunchInstaller -> {
                _updaterState.update {
                    it.copy(downloadState = ApkDownloadUiState.ReadyToInstall(apkFile))
                }
                onLaunchIntent(action.intent)
            }
            is ApkInstallAction.RequestUnknownSourcesPermission -> {
                _updaterState.update {
                    it.copy(
                        downloadState = ApkDownloadUiState.AwaitingInstallPermission(
                            apkFile = apkFile,
                            settingsIntent = action.settingsIntent,
                        ),
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        updaterRepository.cleanCachedApks()
        _updaterState.update { it.copy(downloadState = ApkDownloadUiState.Idle) }
    }

    fun dismissUpdateSheet() {
        if (_updaterState.value.downloadState is ApkDownloadUiState.Downloading) {
            cancelDownload()
        }
        _updaterState.update {
            it.copy(
                availableUpdate = null,
                downloadState = ApkDownloadUiState.Idle,
            )
        }
    }

    fun consumeSnackbar() {
        _updaterState.update { it.copy(snackbarMessage = null) }
    }

    fun exportBackupZip(destinationUri: Uri?) {
        if (destinationUri == null || _updaterState.value.isBackupBusy) return
        viewModelScope.launch {
            _updaterState.update { it.copy(isBackupBusy = true, snackbarMessage = null) }
            localBackupManager.exportBackupToUri(destinationUri)
                .onSuccess { count ->
                    _updaterState.update {
                        it.copy(
                            isBackupBusy = false,
                            snackbarMessage = "Backup .zip esportato con successo ($count volumi e dati locali)",
                        )
                    }
                }
                .onFailure { err ->
                    _updaterState.update {
                        it.copy(
                            isBackupBusy = false,
                            snackbarMessage = err.localizedMessage ?: "Errore durante l'esportazione del backup",
                        )
                    }
                }
        }
    }

    fun importBackupZip(sourceUri: Uri?) {
        if (sourceUri == null || _updaterState.value.isBackupBusy) return
        viewModelScope.launch {
            _updaterState.update { it.copy(isBackupBusy = true, snackbarMessage = null) }
            localBackupManager.importBackupFromUri(sourceUri)
                .onSuccess { summary ->
                    syncScheduler.enqueueImmediateSync(replaceExisting = false)
                    _updaterState.update {
                        it.copy(
                            isBackupBusy = false,
                            snackbarMessage = "Ripristinati ${summary.restoredItemsCount} volumi, " +
                                "${summary.restoredProgressCount} progressi e ${summary.restoredNotesAndClipsCount} note/ritagli",
                        )
                    }
                }
                .onFailure { err ->
                    _updaterState.update {
                        it.copy(
                            isBackupBusy = false,
                            snackbarMessage = err.localizedMessage ?: "Archivio di backup .zip non valido",
                        )
                    }
                }
        }
    }
}
