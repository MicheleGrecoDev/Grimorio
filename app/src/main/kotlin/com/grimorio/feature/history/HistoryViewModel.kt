package com.grimorio.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grimorio.core.database.dao.ReadingHistoryDao
import com.grimorio.core.database.entity.HistoryListRow
import com.grimorio.core.database.mapper.toDomain
import com.grimorio.core.model.LibraryItem
import com.grimorio.core.model.ReadingStatus
import com.grimorio.core.model.util.HistoryDateFilter
import com.grimorio.core.model.util.HistoryDateGroup
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HistoryEntry(
    val item: LibraryItem,
    val sessionTimestamp: Long,
    val sessionPages: Int,
    val sessionDurationMillis: Long,
    val currentPage: Int,
    val totalPages: Int,
    val percent: Int,
    val status: ReadingStatus,
    val group: HistoryDateGroup,
)

data class HistoryUiState(
    val isLoading: Boolean = true,
    val totalEntries: Int = 0,
    val sections: List<Pair<HistoryDateGroup, List<HistoryEntry>>> = emptyList(),
    val filter: HistoryDateFilter = HistoryDateFilter.ALL,
    val pendingDelete: HistoryEntry? = null,
    val showClearAllDialog: Boolean = false,
    val message: String? = null,
)

class HistoryViewModel(
    private val historyDao: ReadingHistoryDao,
) : ViewModel() {

    private val filter = MutableStateFlow(HistoryDateFilter.ALL)
    private val pendingDelete = MutableStateFlow<HistoryEntry?>(null)
    private val showClearAll = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<HistoryUiState> = combine(
        historyDao.observeHistoryList().map { rows -> rows.map { it.toEntry() } },
        filter,
        pendingDelete,
        showClearAll,
        message,
    ) { entries, f, pending, clearAll, msg ->
        val sections = entries
            .filter { f.accepts(it.group) }
            .groupBy { it.group }
            .toSortedMap()
            .map { (group, list) -> group to list }
        HistoryUiState(
            isLoading = false,
            totalEntries = entries.size,
            sections = sections,
            filter = f,
            pendingDelete = pending,
            showClearAllDialog = clearAll,
            message = msg,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    fun setFilter(value: HistoryDateFilter) { filter.value = value }

    fun requestDelete(entry: HistoryEntry) { pendingDelete.value = entry }

    fun dismissDelete() { pendingDelete.value = null }

    /** [resetProgress] = false: only the history entry goes away; true: the saved page is zeroed too. */
    fun confirmDelete(resetProgress: Boolean) {
        val entry = pendingDelete.value ?: return
        pendingDelete.value = null
        viewModelScope.launch {
            historyDao.deleteItemHistory(entry.item.id, resetProgress)
            message.value = if (resetProgress) {
                "Cronologia e avanzamento di “${entry.item.title}” azzerati"
            } else {
                "“${entry.item.title}” rimosso dalla cronologia"
            }
        }
    }

    fun requestClearAll() { showClearAll.value = true }

    fun dismissClearAll() { showClearAll.value = false }

    fun confirmClearAll() {
        showClearAll.value = false
        viewModelScope.launch {
            historyDao.clearAllHistory()
            message.value = "Cronologia cancellata"
        }
    }

    fun consumeMessage() { message.value = null }

    private fun HistoryListRow.toEntry(): HistoryEntry {
        val total = totalPages ?: 0
        val current = currentPage ?: 0
        val pct = ((progressPercent ?: 0f) * 100).toInt()
        val st = status ?: ReadingStatus.UNREAD
        return HistoryEntry(
            item = item.toDomain(),
            sessionTimestamp = sessionTimestamp,
            sessionPages = sessionPages,
            sessionDurationMillis = sessionDurationMillis,
            currentPage = current,
            totalPages = total,
            percent = pct,
            status = st,
            group = HistoryDateGroup.of(sessionTimestamp),
        )
    }
}
