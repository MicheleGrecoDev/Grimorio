package com.grimorio.feature.history

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.grimorio.app.di.LocalAppContainer
import com.grimorio.app.ui.icons.GrimorioIcons
import com.grimorio.app.ui.theme.rememberBoundsTransform
import com.grimorio.core.model.BookCategory
import com.grimorio.core.model.util.HistoryDateFilter
import com.grimorio.core.model.util.formatDurationShort
import com.grimorio.feature.library.BookCoverThumbnail

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HistoryRoute(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onNavigateBack: () -> Unit,
    onOpenDetails: (itemId: Long) -> Unit,
) {
    val container = LocalAppContainer.current
    val viewModel: HistoryViewModel = viewModel {
        HistoryViewModel(historyDao = container.readingHistoryDao)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    HistoryScreen(
        state = state,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        onNavigateBack = onNavigateBack,
        onOpenDetails = onOpenDetails,
        onFilterChange = viewModel::setFilter,
        onRequestDelete = viewModel::requestDelete,
        onDismissDelete = viewModel::dismissDelete,
        onConfirmDelete = viewModel::confirmDelete,
        onRequestClearAll = viewModel::requestClearAll,
        onDismissClearAll = viewModel::dismissClearAll,
        onConfirmClearAll = viewModel::confirmClearAll,
        onMessageShown = viewModel::consumeMessage,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun HistoryScreen(
    state: HistoryUiState,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onNavigateBack: () -> Unit,
    onOpenDetails: (Long) -> Unit,
    onFilterChange: (HistoryDateFilter) -> Unit,
    onRequestDelete: (HistoryEntry) -> Unit,
    onDismissDelete: () -> Unit,
    onConfirmDelete: (resetProgress: Boolean) -> Unit,
    onRequestClearAll: () -> Unit,
    onDismissClearAll: () -> Unit,
    onConfirmClearAll: () -> Unit,
    onMessageShown: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            onMessageShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Cronologia", fontWeight = FontWeight.Black) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(GrimorioIcons.ArrowBack, contentDescription = "Indietro")
                    }
                },
                actions = {
                    IconButton(onClick = onRequestClearAll, enabled = state.totalEntries > 0) {
                        Icon(GrimorioIcons.DeleteOutline, contentDescription = "Cancella tutta la cronologia")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(HistoryDateFilter.entries.toList()) { f ->
                    FilterChip(
                        selected = state.filter == f,
                        onClick = { onFilterChange(f) },
                        label = { Text(f.label) },
                        shape = CircleShape,
                    )
                }
            }

            when {
                state.isLoading -> Box(Modifier.fillMaxSize())
                state.sections.isEmpty() -> EmptyHistory(isFiltered = state.totalEntries > 0)
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    state.sections.forEach { (group, entries) ->
                        item(key = "header_${group.name}") {
                            Text(
                                text = group.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 12.dp, start = 4.dp),
                            )
                        }
                        items(entries, key = { "item_${it.item.id}" }) { entry ->
                            HistoryRow(
                                entry = entry,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope,
                                onClick = { onOpenDetails(entry.item.id) },
                                onRequestDelete = { onRequestDelete(entry) },
                            )
                        }
                    }
                }
            }
        }
    }

    state.pendingDelete?.let { entry ->
        ClearItemHistoryDialog(
            itemTitle = entry.item.title,
            onConfirm = onConfirmDelete,
            onDismiss = onDismissDelete,
        )
    }

    if (state.showClearAllDialog) {
        val haptic = LocalHapticFeedback.current
        AlertDialog(
            onDismissRequest = onDismissClearAll,
            shape = RoundedCornerShape(32.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            icon = { Icon(GrimorioIcons.DeleteOutline, contentDescription = null) },
            title = { Text("Cancella tutta la cronologia?", fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "Verranno eliminate tutte le sessioni di lettura di tutta la libreria, comprese le " +
                        "statistiche collegate. L'avanzamento dei singoli volumi e i file originali " +
                        "restano intatti.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onConfirmClearAll()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) { Text("Cancella tutto") }
            },
            dismissButton = { TextButton(onClick = onDismissClearAll) { Text("Annulla") } },
        )
    }
}

@Composable
private fun EmptyHistory(isFiltered: Boolean) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                GrimorioIcons.History,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = if (isFiltered) "Nessuna lettura in questo periodo" else "Nessuna lettura ancora",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Le sessioni di lettura appariranno qui.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
private fun HistoryRow(
    entry: HistoryEntry,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onClick: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    // Swipe opens the confirmation dialog and always snaps back: nothing is deleted without confirm.
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value != SwipeToDismissBoxValue.Settled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onRequestDelete()
            }
            false
        },
    )

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    contentAlignment = if (dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd) {
                        Alignment.CenterStart
                    } else {
                        Alignment.CenterEnd
                    },
                ) {
                    Icon(
                        GrimorioIcons.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        },
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                with(sharedTransitionScope) {
                    BookCoverThumbnail(
                        coverPath = entry.item.coverCachePath,
                        title = entry.item.title,
                        contentDescription = entry.item.talkBackDescription(),
                        hasError = entry.item.hasError,
                        modifier = Modifier
                            .width(64.dp)
                            .aspectRatio(0.70f)
                            .clip(RoundedCornerShape(14.dp))
                            .sharedElement(
                                rememberSharedContentState(key = "cover_history_${entry.item.id}"),
                                animatedVisibilityScope = animatedVisibilityScope,
                                boundsTransform = rememberBoundsTransform(),
                            ),
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = entry.item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${categoryLabel(entry.item.category)} • ${entry.item.format.name}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (entry.totalPages > 0) {
                        Text(
                            text = "Pag. ${entry.currentPage + 1}/${entry.totalPages} • ${entry.percent}%",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        LinearProgressIndicator(
                            progress = { entry.percent / 100f },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        )
                    }
                    Text(
                        text = "Sessione: ${entry.sessionPages} pag. • ${formatDurationShort(entry.sessionDurationMillis)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ReadingStatusBadge(entry.status)
                }

                IconButton(onClick = onRequestDelete) {
                    Icon(
                        GrimorioIcons.DeleteOutline,
                        contentDescription = "Cancella cronologia di ${entry.item.title}",
                    )
                }
            }
        }
    }
}

private fun categoryLabel(category: BookCategory): String = when (category) {
    BookCategory.MANGA -> "Manga"
    BookCategory.COMIC -> "Comic"
    BookCategory.BOOK -> "Libro"
}
