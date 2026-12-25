package com.grimorio.feature.orders

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.core.database.entity.LibraryItemEntity
import com.grimorio.feature.library.BookCoverThumbnail

@Composable
fun ReadingOrderDetailRoute(orderId: Long, onNavigateBack: () -> Unit, onOpenDetails: (Long) -> Unit) {
    val container = LocalAppContainer.current
    val vm: ReadingOrderDetailViewModel = viewModel(key = "order_$orderId") {
        ReadingOrderDetailViewModel(orderId, container.readingOrderDao, container.libraryDao)
    }
    val order by vm.order.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val library by vm.library.collectAsStateWithLifecycle()
    ReadingOrderDetailScreen(
        title = order?.name ?: "",
        description = order?.description,
        dbItems = items,
        library = library,
        onNavigateBack = onNavigateBack,
        onOpenDetails = onOpenDetails,
        onAdd = vm::addItems,
        onRemove = vm::remove,
        onReorder = vm::reorder,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingOrderDetailScreen(
    title: String,
    description: String?,
    dbItems: List<LibraryItemEntity>,
    library: List<LibraryItemEntity>,
    onNavigateBack: () -> Unit,
    onOpenDetails: (Long) -> Unit,
    onAdd: (List<Long>) -> Unit,
    onRemove: (itemId: Long, remaining: List<Long>) -> Unit,
    onReorder: (List<Long>) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    var showPicker by remember { mutableStateOf(false) }

    // Local copy so the list reorders live while dragging; DB is written once on drop.
    var items by remember { mutableStateOf(dbItems) }
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(dbItems) { if (draggingId == null) items = dbItems }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!description.isNullOrBlank()) {
                            Text(description, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(GrimorioIcons.ArrowBack, "Indietro") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showPicker = true },
                icon = { Icon(GrimorioIcons.Add, null) },
                text = { Text("Aggiungi volumi") },
                shape = CircleShape,
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), Alignment.Center) {
                Text("Nessun volume. Aggiungine da qualsiasi cartella.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items, key = { it.id }) { item ->
                    val isDragging = draggingId == item.id
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (isDragging) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isDragging) {
                                    Modifier.zIndex(1f).graphicsLayer { translationY = dragOffset }.shadow(8.dp, RoundedCornerShape(20.dp))
                                } else {
                                    Modifier
                                },
                            )
                            .clickable { onOpenDetails(item.id) },
                    ) {
                        Row(
                            Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text("${items.indexOf(item) + 1}", style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(26.dp))
                            BookCoverThumbnail(
                                coverPath = item.coverCachePath, title = item.title,
                                contentDescription = item.title, hasError = item.hasError,
                                modifier = Modifier.width(44.dp).aspectRatio(0.70f).clip(RoundedCornerShape(10.dp)),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(item.title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(item.folderPath.trim('/').ifBlank { "Libreria" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { onRemove(item.id, items.filter { it.id != item.id }.map { it.id }) }) {
                                Icon(GrimorioIcons.Close, "Rimuovi dall'ordine")
                            }
                            // Long-press the handle, then drag to reorder
                            Icon(
                                GrimorioIcons.DragHandle, "Trascina per riordinare",
                                modifier = Modifier.pointerInput(item.id) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            draggingId = item.id; dragOffset = 0f
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragOffset += amount.y
                                            val infos = listState.layoutInfo.visibleItemsInfo
                                            val current = infos.firstOrNull { it.key == item.id } ?: return@detectDragGesturesAfterLongPress
                                            val center = current.offset + current.size / 2f + dragOffset
                                            val target = infos.firstOrNull {
                                                it.key != item.id && center >= it.offset && center <= it.offset + it.size
                                            }
                                            if (target != null) {
                                                val from = items.indexOfFirst { it.id == item.id }
                                                val to = items.indexOfFirst { it.id == target.key }
                                                if (from >= 0 && to >= 0 && from != to) {
                                                    items = items.toMutableList().apply { add(to, removeAt(from)) }
                                                    dragOffset += (current.offset - target.offset)
                                                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                                }
                                            }
                                        },
                                        onDragEnd = {
                                            draggingId = null; dragOffset = 0f
                                            onReorder(items.map { it.id })
                                        },
                                        onDragCancel = {
                                            draggingId = null; dragOffset = 0f
                                            items = dbItems
                                        },
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPicker) {
        VolumePickerSheet(
            library = library,
            alreadyIn = items.map { it.id }.toSet(),
            onDismiss = { showPicker = false },
            onConfirm = { ids -> onAdd(ids); showPicker = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VolumePickerSheet(
    library: List<LibraryItemEntity>,
    alreadyIn: Set<Long>,
    onDismiss: () -> Unit,
    onConfirm: (List<Long>) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val selected = remember { mutableStateListOf<Long>() }
    val filtered = remember(query, library) {
        library.filter { it.id !in alreadyIn && (query.isBlank() || it.title.contains(query, true) || it.folderPath.contains(query, true)) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(query, { query = it }, label = { Text("Cerca titolo o cartella") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth().padding(vertical = 4.dp)) {
                items(filtered, key = { it.id }) { item ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            if (item.id in selected) selected.remove(item.id) else selected.add(item.id)
                        }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = item.id in selected, onCheckedChange = null)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(item.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.folderPath.trim('/').ifBlank { "Libreria" }, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Button(
                onClick = { onConfirm(selected.toList()) },
                enabled = selected.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) { Text("Aggiungi (${selected.size})") }
        }
    }
}
