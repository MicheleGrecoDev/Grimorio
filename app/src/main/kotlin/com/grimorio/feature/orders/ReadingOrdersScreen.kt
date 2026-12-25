package com.grimorio.feature.orders

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.app.ui.icons.GrimorioIcons

@Composable
fun ReadingOrdersRoute(onNavigateBack: () -> Unit, onOpenOrder: (Long) -> Unit) {
    val container = LocalAppContainer.current
    val vm: ReadingOrdersViewModel = viewModel { ReadingOrdersViewModel(container.readingOrderDao) }
    val orders by vm.orders.collectAsStateWithLifecycle()
    ReadingOrdersScreen(
        orders = orders,
        onNavigateBack = onNavigateBack,
        onOpenOrder = onOpenOrder,
        onCreate = vm::create,
        onDelete = vm::delete,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingOrdersScreen(
    orders: List<com.grimorio.core.database.entity.ReadingOrderWithCount>?,
    onNavigateBack: () -> Unit,
    onOpenOrder: (Long) -> Unit,
    onCreate: (String, String) -> Unit,
    onDelete: (Long) -> Unit,
) {
    var showCreate by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Long?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ordini di lettura", fontWeight = FontWeight.Black) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) { Icon(GrimorioIcons.ArrowBack, "Indietro") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreate = true },
                icon = { Icon(GrimorioIcons.Add, null) },
                text = { Text("Nuovo ordine") },
                shape = CircleShape,
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        when {
            orders == null -> Box(Modifier.fillMaxSize())
            orders.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), Alignment.Center) {
                Text(
                    "Crea una playlist trasversale di volumi (es. un evento Comics) pescando file da qualsiasi cartella.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(orders, key = { it.order.orderId }) { row ->
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenOrder(row.order.orderId) },
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(row.order.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                                row.order.description?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text("${row.completedCount}/${row.itemCount} letti", style = MaterialTheme.typography.labelMedium)
                                LinearProgressIndicator(
                                    progress = { if (row.itemCount == 0) 0f else row.completedCount / row.itemCount.toFloat() },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            IconButton(onClick = { toDelete = row.order.orderId }) {
                                Icon(GrimorioIcons.DeleteOutline, "Elimina ordine")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            shape = RoundedCornerShape(32.dp),
            title = { Text("Nuovo ordine di lettura", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Nome") }, singleLine = true)
                    OutlinedTextField(desc, { desc = it }, label = { Text("Descrizione (facoltativa)") })
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = { onCreate(name, desc); showCreate = false }) { Text("Crea") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Annulla") } },
        )
    }

    toDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            shape = RoundedCornerShape(32.dp),
            title = { Text("Eliminare l'ordine?") },
            text = { Text("Verrà eliminata solo la playlist: i volumi e i file restano intatti.") },
            confirmButton = { TextButton(onClick = { onDelete(id); toDelete = null }) { Text("Elimina") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Annulla") } },
        )
    }
}
