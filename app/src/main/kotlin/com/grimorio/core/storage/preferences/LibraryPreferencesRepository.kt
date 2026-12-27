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

/**
 * Single source of truth for the unique SAF root folder (`rootFolderUri`) in PreferencesDataStore.
 */
class LibraryPreferencesRepository(
    private val context: Context,
    private val dataStore: DataStore<Preferences>,
) {
    /** Single root folder URI flow (falls back transparently to legacy key if upgrading). */
    val rootFolderUriFlow: Flow<String?> = dataStore.data.map { prefs ->
        prefs[KEY_ROOT_FOLDER_URI] ?: prefs[KEY_LEGACY_LIBRARY_TREE_URI]
    }

    /** Alias kept for existing callers; backed by the exact same single `rootFolderUri`. */
    val libraryTreeUriFlow: Flow<String?> get() = rootFolderUriFlow

    val lastSyncTimestampFlow: Flow<Long?> = dataStore.data.map { prefs ->
        prefs[KEY_LAST_SYNC_TIMESTAMP]
    }

    suspend fun getRootFolderUri(): String? = rootFolderUriFlow.first()

    suspend fun getLibraryTreeUri(): String? = getRootFolderUri()

    /**
     * Takes persistable READ + WRITE permission on the chosen SAF root directory immediately
     * after `OpenDocumentTree` selection, releases stale permissions from any old root directory,
     * and stores the single `rootFolderUri` in PreferencesDataStore.
     */
    suspend fun persistRootFolderUri(treeUri: Uri) {
        val resolver = context.contentResolver
        val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        try {
            resolver.takePersistableUriPermission(treeUri, rwFlags)
        } catch (_: SecurityException) {
            try {
                // Fallback strictly if a read-only external provider refuses the WRITE bit
                resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (readEx: SecurityException) {
                // Some OEM providers return a tree URI that is already persisted or only grant session access;
                // verify whether we already hold persisted read permission before failing.
                val alreadyPersisted = resolver.persistedUriPermissions.any {
                    it.uri == treeUri && it.isReadPermission
                }
                if (!alreadyPersisted) {
                    throw SecurityException(
                        "Android non ha concesso il permesso permanente per questa cartella. Scegli una sottocartella dedicata (es. Grimorio) nella memoria interna o scheda SD.",
                        readEx,
                    )
                }
            }
        }

        // Release stale persisted permissions for previously selected folders
        for (perm in resolver.persistedUriPermissions) {
            if (perm.uri != treeUri) {
                var releaseFlags = 0
                if (perm.isReadPermission) releaseFlags = releaseFlags or Intent.FLAG_GRANT_READ_URI_PERMISSION
                if (perm.isWritePermission) releaseFlags = releaseFlags or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                if (releaseFlags != 0) {
                    runCatching { resolver.releasePersistableUriPermission(perm.uri, releaseFlags) }
                }
            }
        }

        dataStore.edit { prefs ->
            prefs[KEY_ROOT_FOLDER_URI] = treeUri.toString()
            prefs.remove(KEY_LEGACY_LIBRARY_TREE_URI)
        }
    }

    suspend fun persistLibraryTreeUri(treeUri: Uri) = persistRootFolderUri(treeUri)

    /** Verifies whether Android still holds a valid persisted READ permission for [treeUri]. */
    fun hasValidReadPermission(treeUri: Uri): Boolean {
        return context.contentResolver.persistedUriPermissions.any { perm ->
            perm.uri == treeUri && perm.isReadPermission
        }
    }

    suspend fun hasWritePermissionForLibraryTree(): Boolean {
        val uriStr = getRootFolderUri() ?: return false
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
        private val KEY_ROOT_FOLDER_URI = stringPreferencesKey("root_folder_uri")
        private val KEY_LEGACY_LIBRARY_TREE_URI = stringPreferencesKey("library_tree_uri")
        private val KEY_LAST_SYNC_TIMESTAMP = longPreferencesKey("last_sync_timestamp")
    }
}
