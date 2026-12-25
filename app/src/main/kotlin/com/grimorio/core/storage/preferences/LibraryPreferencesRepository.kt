package com.grimorio.core.storage.preferences

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class LibraryPreferencesRepository(
    private val context: Context,
    private val dataStore: DataStore<Preferences>,
) {
    val libraryTreeUriFlow: Flow<String?> = dataStore.data.map { prefs ->
        prefs[KEY_LIBRARY_TREE_URI]
    }

    val lastSyncTimestampFlow: Flow<Long?> = dataStore.data.map { prefs ->
        prefs[KEY_LAST_SYNC_TIMESTAMP]
    }

    suspend fun getLibraryTreeUri(): String? = libraryTreeUriFlow.first()

    /**
     * Persists SAF tree access permissions. Requests READ + WRITE (so Grimorio Wi-Fi Drop can add
     * brand-new incoming files without ever modifying/renaming/deleting existing user files),
     * gracefully falling back to READ-ONLY if the provider does not offer write access.
     */
    suspend fun persistLibraryTreeUri(treeUri: Uri) {
        val readWriteFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.takePersistableUriPermission(treeUri, readWriteFlags)
        }.onFailure {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        dataStore.edit { prefs ->
            prefs[KEY_LIBRARY_TREE_URI] = treeUri.toString()
        }
    }

    suspend fun hasWritePermissionForLibraryTree(): Boolean {
        val uriStr = getLibraryTreeUri() ?: return false
        val target = runCatching { Uri.parse(uriStr) }.getOrNull() ?: return false
        return context.contentResolver.persistedUriPermissions.any { perm ->
            perm.uri == target && perm.isWritePermission
        }
    }

    suspend fun recordSyncCompleted(timestampMillis: Long = System.currentTimeMillis()) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_SYNC_TIMESTAMP] = timestampMillis
        }
    }

    companion object {
        private val KEY_LIBRARY_TREE_URI = stringPreferencesKey("library_tree_uri")
        private val KEY_LAST_SYNC_TIMESTAMP = longPreferencesKey("last_sync_timestamp")
    }
}
