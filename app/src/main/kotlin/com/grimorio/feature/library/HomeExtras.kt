package com.grimorio.feature.library

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.app.ui.theme.LocalUserPreferences
import com.grimorio.core.database.dao.SmartShelfDao
import com.grimorio.core.database.mapper.toDomain
import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.LibraryItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.sqrt

enum class SmartShelf(val label: String) {
    SHORT("Letture brevi"),
    FORGOTTEN("Dimenticati"),
    RECENT("Appena aggiunti"),
}

data class SurpriseState(
    val visible: Boolean = false,
    val category: BookCategory? = null,
    val item: LibraryItem? = null,
    val nothingFound: Boolean = false,
    val drawCount: Int = 0,
)

class HomeExtrasViewModel(private val dao: SmartShelfDao) : ViewModel() {

    private fun <T> kotlinx.coroutines.flow.Flow<List<T>>.hot(): StateFlow<List<T>> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val thirtyDaysAgo = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000

    val shortReads = dao.observeShortReads(60).map { l -> l.map { it.toDomain() } }.hot()
    val forgotten = dao.observeForgotten(thirtyDaysAgo).map { l -> l.map { it.toDomain() } }.hot()
    val recent = dao.observeRecentlyAdded(15).map { l -> l.map { it.toDomain() } }.hot()

    private val _selected = MutableStateFlow<SmartShelf?>(null)
    val selected: StateFlow<SmartShelf?> = _selected.asStateFlow()
    fun toggleShelf(shelf: SmartShelf) { _selected.value = if (_selected.value == shelf) null else shelf }

    private val _surprise = MutableStateFlow(SurpriseState())
    val surprise: StateFlow<SurpriseState> = _surprise.asStateFlow()

    fun openSurprise() { _surprise.value = _surprise.value.copy(visible = true); draw() }
    fun closeSurprise() { _surprise.value = _surprise.value.copy(visible = false) }
    fun setSurpriseCategory(c: BookCategory?) { _surprise.value = _surprise.value.copy(category = c); draw() }

    fun draw() {
        viewModelScope.launch {
            val pick = dao.pickRandomUnread(_surprise.value.category?.name)?.toDomain()
            _surprise.value = _surprise.value.copy(
                item = pick, nothingFound = pick == null, drawCount = _surprise.value.drawCount + 1,
            )
        }
    }
}

@Composable
fun rememberHomeExtras(): HomeExtrasViewModel {
    val container = LocalAppContainer.current
    return viewModel { HomeExtrasViewModel(container.smartShelfDao) }
}

/** Chips for the dynamic shelves + horizontal cover strip of the selected one. */
@Composable
fun SmartShelvesBar(vm: HomeExtrasViewModel, onOpenDetails: (Long, String) -> Unit) {
    val selected by vm.selected.collectAsStateWithLifecycle()
    val short by vm.shortReads.collectAsStateWithLifecycle()
    val forgotten by vm.forgotten.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    fun listFor(s: SmartShelf) = when (s) { SmartShelf.SHORT -> short; SmartShelf.FORGOTTEN -> forgotten; SmartShelf.RECENT -> recent }

    Column {
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SmartShelf.entries.toList()) { shelf ->
                FilterChip(
                    selected = selected == shelf,
                    onClick = { vm.toggleShelf(shelf) },
                    label = { Text("${shelf.label} (${listFor(shelf).size})") },
                    shape = CircleShape,
                )
            }
        }
        selected?.let { shelf ->
            val list = listFor(shelf)
            if (list.isEmpty()) {
                Text("Nessun volume in questo scaffale", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp, 8.dp))
            } else {
                LazyRow(
                    contentPadding = PaddingValues(16.dp, 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(list, key = { it.id }) { item ->
                        Column(Modifier.width(92.dp).clickable { onOpenDetails(item.id, "shelf") }) {
                            BookCoverThumbnail(
                                coverPath = item.coverCachePath, title = item.title,
                                contentDescription = item.talkBackDescription(), hasError = item.hasError,
                                modifier = Modifier.fillMaxWidth().aspectRatio(0.70f).clip(RoundedCornerShape(14.dp)),
                            )
                            Text(item.title, style = MaterialTheme.typography.labelSmall, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Dice button + overflow menu (Ordini di lettura / Scrapbook / Statistiche / Scaffale Protetto). */
@Composable
fun RowScope.HomeActions(
    vm: HomeExtrasViewModel,
    onOpenOrders: () -> Unit,
    onOpenCollections: (Int) -> Unit = {},
    onOpenWifiDrop: () -> Unit = {},
    onOpenProtectedShelf: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    IconButton(onClick = vm::openSurprise) { Icon(GrimorioIcons.Casino, contentDescription = "Sorprendimi") }
    IconButton(onClick = { menu = true }) { Icon(GrimorioIcons.MoreVert, contentDescription = "Altro") }
    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
        DropdownMenuItem(text = { Text("Grimorio Wi-Fi Drop") }, onClick = { menu = false; onOpenWifiDrop() })
        DropdownMenuItem(text = { Text("Ordini di lettura") }, onClick = { menu = false; onOpenOrders() })
        DropdownMenuItem(text = { Text("Scrapbook & Ritagli") }, onClick = { menu = false; onOpenCollections(0) })
        DropdownMenuItem(text = { Text("Statistiche & Heatmap") }, onClick = { menu = false; onOpenCollections(1) })
        DropdownMenuItem(text = { Text("Scaffale Protetto") }, onClick = { menu = false; onOpenProtectedShelf() })
    }
}

/** "Sorprendimi": random UNREAD volume card + optional shake-to-draw. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SurpriseHost(vm: HomeExtrasViewModel, onStartReading: (Long) -> Unit) {
    val state by vm.surprise.collectAsStateWithLifecycle()
    val prefs = LocalUserPreferences.current
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current

    // Shake detection (accelerometer) only while Home is composed and the option is on
    val shakeEnabled = prefs.shakeToSurprise
    val currentOpen by rememberUpdatedState(vm::openSurprise)
    DisposableEffect(shakeEnabled) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var last = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val g = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]) /
                    SensorManager.GRAVITY_EARTH
                val now = System.currentTimeMillis()
                if (g > 2.7f && now - last > 1200) { last = now; currentOpen() }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit
        }
        if (shakeEnabled && sm != null && sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm?.unregisterListener(listener) }
    }

    if (!state.visible) return
    ModalBottomSheet(onDismissRequest = vm::closeSurprise) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Sorprendimi", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf<Pair<BookCategory?, String>>(null to "Tutti", BookCategory.MANGA to "Manga",
                    BookCategory.COMIC to "Comic", BookCategory.BOOK to "Libri").forEach { (cat, label) ->
                    FilterChip(selected = state.category == cat, onClick = { vm.setSurpriseCategory(cat) },
                        label = { Text(label) }, shape = CircleShape)
                }
            }

            AnimatedContent(
                targetState = state.item to state.drawCount,
                transitionSpec = {
                    (scaleIn(spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow), initialScale = 0.7f) + fadeIn()) togetherWith
                        (scaleOut(targetScale = 0.9f) + fadeOut())
                },
                label = "surprise",
            ) { (item, _) ->
                if (item == null) {
                    Text(
                        if (state.nothingFound) "Nessun volume da iniziare in questa categoria 🎉" else "…",
                        textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 40.dp),
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BookCoverThumbnail(
                            coverPath = item.coverCachePath, title = item.title,
                            contentDescription = item.talkBackDescription(), hasError = item.hasError,
                            modifier = Modifier.height(240.dp).aspectRatio(0.70f).clip(RoundedCornerShape(24.dp)),
                        )
                        Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(item.displayFolderName, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(
                    onClick = { haptic.performHapticFeedback(HapticFeedbackType.ContextClick); vm.draw() },
                    modifier = Modifier.weight(1f),
                ) { Text("Estrai un altro", fontWeight = FontWeight.Bold) }
                Button(
                    enabled = state.item != null,
                    onClick = { state.item?.let { vm.closeSurprise(); onStartReading(it.id) } },
                    modifier = Modifier.weight(1f),
                ) { Text("Inizia ora", fontWeight = FontWeight.Bold) }
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Scuoti il telefono per estrarre", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = prefs.shakeToSurprise,
                    onCheckedChange = { v ->
                        scope.launch { container.userPreferencesRepository.update { it.copy(shakeToSurprise = v) } }
                    },
                )
            }
        }
    }
}
