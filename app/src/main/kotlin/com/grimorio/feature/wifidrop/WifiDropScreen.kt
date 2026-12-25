package com.grimorio.feature.wifidrop

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.core.database.dao.HiddenFolderDao
import com.grimorio.core.storage.preferences.LibraryPreferencesRepository
import com.grimorio.core.storage.sync.LibrarySyncScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WifiDropUiState(
    val serverUrl: String? = null,
    val errorMessage: String? = null,
    val hasWritePermission: Boolean = true,
    val transfers: List<DroppedFileProgress> = emptyList(),
)

class WifiDropViewModel(
    context: Context,
    private val preferencesRepository: LibraryPreferencesRepository,
    private val hiddenFolderDao: HiddenFolderDao,
    syncScheduler: LibrarySyncScheduler,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WifiDropUiState())
    val uiState: StateFlow<WifiDropUiState> = _uiState.asStateFlow()

    private val server = WifiDropServer(
        context = context.applicationContext,
        treeUriProvider = {
            preferencesRepository.getLibraryTreeUri()?.let { runCatching { Uri.parse(it) }.getOrNull() }
        },
        foldersProvider = {
            runCatching { hiddenFolderDao.observeLibraryFolders().first() }.getOrDefault(emptyList())
        },
        syncScheduler = syncScheduler,
        onTransferUpdate = ::recordTransferUpdate,
    )

    fun startServerOnForeground() {
        viewModelScope.launch {
            val hasWrite = preferencesRepository.hasWritePermissionForLibraryTree()
            val started = server.start()
            started.onSuccess { url ->
                _uiState.update {
                    it.copy(
                        serverUrl = url,
                        errorMessage = null,
                        hasWritePermission = hasWrite,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        serverUrl = null,
                        errorMessage = err.localizedMessage ?: "Impossibile avviare il server Wi-Fi Drop",
                        hasWritePermission = hasWrite,
                    )
                }
            }
        }
    }

    /** Mandatory privacy rule: immediately stops the LAN server when the screen leaves foreground (`ON_STOP`). */
    fun stopServerImmediately() {
        server.stop()
        _uiState.update { it.copy(serverUrl = null) }
    }

    fun onReauthorizeFolderWrite(treeUri: Uri?) {
        if (treeUri == null) return
        viewModelScope.launch {
            runCatching {
                preferencesRepository.persistLibraryTreeUri(treeUri)
                val hasWrite = preferencesRepository.hasWritePermissionForLibraryTree()
                _uiState.update { it.copy(hasWritePermission = hasWrite) }
            }
        }
    }

    private fun recordTransferUpdate(progress: DroppedFileProgress) {
        _uiState.update { current ->
            val key = "${progress.folderPath}/${progress.fileName}"
            val updatedList = current.transfers.toMutableList()
            val idx = updatedList.indexOfFirst { "${it.folderPath}/${it.fileName}" == key }
            if (idx >= 0) {
                updatedList[idx] = progress
            } else {
                updatedList.add(0, progress)
            }
            current.copy(transfers = updatedList.take(50))
        }
    }

    override fun onCleared() {
        server.stop()
        super.onCleared()
    }
}

@Composable
fun WifiDropRoute(
    onNavigateBack: () -> Unit,
) {
    val container = LocalAppContainer.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current

    val vm: WifiDropViewModel = viewModel {
        WifiDropViewModel(
            context = context,
            preferencesRepository = container.preferencesRepository,
            hiddenFolderDao = container.hiddenFolderDao,
            syncScheduler = container.syncScheduler,
        )
    }
    val uiState by vm.uiState.collectAsStateWithLifecycle()

    val folderWriteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = vm::onReauthorizeFolderWrite,
    )

    // Strictly bind HTTP server lifecycle to ON_START .. ON_STOP + keep screen awake while active
    DisposableEffect(lifecycleOwner) {
        val prevKeepOn = view.keepScreenOn
        view.keepScreenOn = true
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> vm.startServerOnForeground()
                Lifecycle.Event.ON_STOP -> vm.stopServerImmediately()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            view.keepScreenOn = prevKeepOn
            vm.stopServerImmediately()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    WifiDropScreen(
        uiState = uiState,
        onNavigateBack = onNavigateBack,
        onRetryStart = vm::startServerOnForeground,
        onAuthorizeFolderWrite = { folderWriteLauncher.launch(null) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WifiDropScreen(
    uiState: WifiDropUiState,
    onNavigateBack: () -> Unit,
    onRetryStart: () -> Unit,
    onAuthorizeFolderWrite: () -> Unit,
) {
    val highContrast = LocalUserPreferences.current.highContrast
    val border = if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Grimorio Wi-Fi Drop", fontWeight = FontWeight.Black) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(GrimorioIcons.ArrowBack, contentDescription = "Chiudi e spegni server")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Surface(
                    shape = CircleShape,
                    color = if (uiState.serverUrl != null) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (uiState.serverUrl != null) GrimorioIcons.Wifi else GrimorioIcons.WifiOff,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (uiState.serverUrl != null) {
                                "Server LAN attivo • Si spegne automaticamente uscendo da questa schermata"
                            } else {
                                "Server LAN spento"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            if (!uiState.hasWritePermission) {
                item {
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Autorizza scrittura nuovi file SAF",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Text(
                                text = "Per salvare i nuovi volumi ricevuti via Wi-Fi direttamente nella tua cartella libreria (senza mai modificare i file esistenti), riconferma la cartella SAF.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Button(
                                onClick = onAuthorizeFolderWrite,
                                shape = CircleShape,
                            ) {
                                Text("Autorizza cartella libreria", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            item {
                val url = uiState.serverUrl
                if (url != null) {
                    Card(
                        shape = RoundedCornerShape(28.dp),
                        border = border,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            OfflineQrCodeCanvas(
                                content = url,
                                modifier = Modifier.size(216.dp),
                            )

                            Text(
                                text = "Inquadra il QR Code o apri questo indirizzo dal browser del tuo computer sulla stessa rete Wi-Fi:",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )

                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer,
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = url,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Black,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = uiState.errorMessage ?: "Connettiti a una rete Wi-Fi locale per avviare Wi-Fi Drop.",
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                            )
                            FilledTonalButton(onClick = onRetryStart, shape = CircleShape) {
                                Icon(GrimorioIcons.Refresh, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Riprova connessione LAN", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (uiState.transfers.isNotEmpty()) {
                item {
                    Text(
                        text = "File ricevuti in questa sessione (${uiState.transfers.count { it.completed }})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }

                items(
                    items = uiState.transfers,
                    key = { "${it.folderPath}/${it.fileName}" },
                ) { item ->
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        border = border,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = if (item.folderPath.isBlank()) item.fileName else "${item.folderPath}/${item.fileName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        item.error != null -> "Errore"
                                        item.completed -> "Salvato ✓"
                                        else -> "${(item.fraction * 100).toInt()}%"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = when {
                                        item.error != null -> MaterialTheme.colorScheme.error
                                        item.completed -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            if (!item.completed && item.error == null) {
                                LinearProgressIndicator(
                                    progress = { item.fraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                )
                            }
                            if (item.error != null) {
                                Text(
                                    text = item.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineQrCodeCanvas(
    content: String,
    modifier: Modifier = Modifier,
) {
    val matrix = remember(content) {
        runCatching { QrCodeGenerator.encode(content) }.getOrNull()
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White)
            .padding(16.dp)
            .semantics { contentDescription = "Codice QR per $content" },
        contentAlignment = Alignment.Center,
    ) {
        if (matrix != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val n = matrix.size.coerceAtLeast(1)
                val cell = size.minDimension / n.toFloat()
                for (y in 0 until n) {
                    for (x in 0 until n) {
                        if (matrix[y][x]) {
                            drawRect(
                                color = Color.Black,
                                topLeft = Offset(x * cell, y * cell),
                                size = Size(cell * 1.03f, cell * 1.03f),
                            )
                        }
                    }
                }
            }
        }
    }
}
