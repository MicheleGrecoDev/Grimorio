package com.grimorio.feature.protectedshelf

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grimorio.core.database.dao.HiddenFolderDao
import com.grimorio.core.database.entity.HiddenFolderEntity
import com.grimorio.core.database.mapper.toDomain
import com.grimorio.core.model.LibraryItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Holds the unlock flag for the lifetime of the screen's back-stack entry: popping the screen
 * (or the app going to background, see [lock]) locks the shelf again.
 */
class ProtectedShelfViewModel(private val dao: HiddenFolderDao) : ViewModel() {

    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun onAuthenticated() { _error.value = null; _unlocked.value = true }
    fun onAuthFailed(message: String) { _error.value = message }
    fun lock() { _unlocked.value = false }

    // Data is only collected while unlocked
    val hiddenFolders: StateFlow<List<HiddenFolderEntity>> = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val hiddenItems: StateFlow<List<LibraryItem>> = combine(_unlocked, dao.observeHiddenItems()) { ok, list ->
        if (ok) list.map { it.toDomain() } else emptyList()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Every folder (and ancestor) in the library that is not protected yet; the root is excluded. */
    val candidateFolders: StateFlow<List<String>> = combine(dao.observeLibraryFolders(), dao.observeAll()) { folders, hidden ->
        val protected = hidden.map { it.folderPath }.toSet()
        folders.flatMap { path ->
            val parts = path.trim('/').split('/').filter { it.isNotBlank() }
            parts.indices.map { i -> parts.take(i + 1).joinToString("/") }
        }.distinct().filter { it !in protected && it.isNotBlank() }.sortedBy { it.lowercase() }
    }.map { it }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun protect(folderPath: String) {
        viewModelScope.launch { dao.upsert(HiddenFolderEntity(folderPath = folderPath, isLocked = true)) }
    }

    fun unprotect(folderPath: String) {
        viewModelScope.launch { dao.delete(folderPath) }
    }
}
