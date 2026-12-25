package com.grimorio.feature.protectedshelf

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.feature.library.BookCoverThumbnail

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProtectedShelfRoute(onNavigateBack: () -> Unit, onOpenDetails: (Long) -> Unit) {
    val container = LocalAppContainer.current
    val vm: ProtectedShelfViewModel = viewModel { ProtectedShelfViewModel(container.hiddenFolderDao) }
    val unlocked by vm.unlocked.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val folders by vm.hiddenFolders.collectAsStateWithLifecycle()
    val items by vm.hiddenItems.collectAsStateWithLifecycle()
    val candidates by vm.candidateFolders.collectAsStateWithLifecycle()

    val activity = LocalContext.current.findFragmentActivity()
    val lifecycleOwner = LocalLifecycleOwner.current
    var showPicker by remember { mutableStateOf(false) }

    fun promptAuth() {
        activity?.let {
            BiometricGate.authenticate(
                activity = it,
                title = "Scaffale Protetto",
                subtitle = "Conferma la tua identità per aprire i contenuti nascosti",
                onSuccess = vm::onAuthenticated,
                onFailure = vm::onAuthFailed,
            )
        } ?: vm.onAuthFailed("Autenticazione non disponibile")
    }

    // Ask immediately on entry
    LaunchedEffect(Unit) { if (!vm.unlocked.value) promptAuth() }

    // Re-lock as soon as the app leaves the foreground
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) vm.lock() }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Scaffale Protetto", fontWeight = FontWeight.Black) },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(GrimorioIcons.ArrowBack, "Indietro") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            if (unlocked) {
                ExtendedFloatingActionButton(
                    onClick = { showPicker = true },
                    icon = { Icon(GrimorioIcons.Lock, null) },
                    text = { Text("Proteggi cartella") },
                    shape = CircleShape,
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        if (!unlocked) {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(GrimorioIcons.Lock, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Area bloccata", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black,
                    modifier = Modifier.padding(top = 16.dp))
                Text(
                    error ?: "Usa impronta, volto o PIN del dispositivo.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
                Button(onClick = ::promptAuth) { Text("Sblocca") }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Text("Cartelle protette", style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                }
                if (folders.isEmpty()) {
                    item { Text("Nessuna cartella protetta. I file di una cartella protetta spariscono da Home, Ricerca e Cronologia.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                items(folders, key = { "f_${it.folderPath}" }) { f ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(f.folderPath, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { vm.unprotect(f.folderPath) }) {
                            Icon(GrimorioIcons.Close, "Rimuovi protezione")
                        }
                    }
                }
                if (items.isNotEmpty()) {
                    item {
                        Text("Contenuti nascosti", style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 12.dp))
                    }
                }
                items(items, key = { "i_${it.id}" }) { item ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable { onOpenDetails(item.id) }
                            .padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        BookCoverThumbnail(
                            coverPath = item.coverCachePath, title = item.title,
                            contentDescription = item.talkBackDescription(), hasError = item.hasError,
                            modifier = Modifier.width(48.dp).aspectRatio(0.70f).clip(RoundedCornerShape(10.dp)),
                        )
                        Column {
                            Text(item.title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(item.folderPath, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (showPicker) {
        ModalBottomSheet(onDismissRequest = { showPicker = false }) {
            LazyColumn(Modifier.navigationBarsPadding().padding(horizontal = 16.dp)) {
                item { Text("Scegli la cartella da proteggere", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black, modifier = Modifier.padding(bottom = 8.dp)) }
                items(candidates, key = { it }) { path ->
                    Text(
                        path,
                        Modifier.fillMaxWidth().clickable { vm.protect(path); showPicker = false }.padding(vertical = 14.dp),
                    )
                }
            }
        }
    }
}

