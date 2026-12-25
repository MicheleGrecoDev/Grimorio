package com.grimorio.feature.orders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grimorio.core.database.dao.LibraryDao
import com.grimorio.core.database.dao.ReadingOrderDao
import com.grimorio.core.database.entity.LibraryItemEntity
import com.grimorio.core.database.entity.ReadingOrderEntity
import com.grimorio.core.database.entity.ReadingOrderWithCount
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ReadingOrdersViewModel(private val dao: ReadingOrderDao) : ViewModel() {

    val orders: StateFlow<List<ReadingOrderWithCount>?> = dao.observeOrders()
        .map<List<ReadingOrderWithCount>, List<ReadingOrderWithCount>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun create(name: String, description: String) {
        val clean = name.trim().ifBlank { return }
        viewModelScope.launch {
            dao.insertOrder(
                ReadingOrderEntity(
                    name = clean,
                    description = description.trim().takeIf { it.isNotBlank() },
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun delete(orderId: Long) {
        viewModelScope.launch { dao.deleteOrder(orderId) }
    }
}

class ReadingOrderDetailViewModel(
    private val orderId: Long,
    private val dao: ReadingOrderDao,
    libraryDao: LibraryDao,
) : ViewModel() {

    val order: StateFlow<ReadingOrderEntity?> = dao.observeOrder(orderId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val items: StateFlow<List<LibraryItemEntity>> = dao.observeOrderItems(orderId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Whole (non-protected) library, for the "add volumes" picker. */
    val library: StateFlow<List<LibraryItemEntity>> = libraryDao.observeAllItemsWithProgress()
        .map { list -> list.map { it.item } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addItems(ids: List<Long>) {
        if (ids.isEmpty()) return
        viewModelScope.launch { dao.addItems(orderId, ids) }
    }

    fun remove(itemId: Long, remainingInOrder: List<Long>) {
        viewModelScope.launch { dao.removeItemAndCompact(orderId, itemId, remainingInOrder) }
    }

    /** Called once on drop with the final order. */
    fun reorder(orderedIds: List<Long>) {
        viewModelScope.launch { dao.reorder(orderId, orderedIds) }
    }
}
