package com.grimorio.core.storage.preferences

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.grimorio.core.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Single source of truth for the unique SAF root folder (`rootFolderUri`) stored in
 * [UserPreferencesRepository] (PreferencesDataStore), with transparent fallback to legacy
 * `grimorio_library_prefs` for seamless upgrades.
 */
class LibraryPreferencesRepository(
    private val context: Context,
    private val legacyDataStore: DataStore<Preferences>,
    private val userPreferencesRepository: UserPreferencesRepository,
) {
    /** Single root folder URI flow backed by [UserPreferencesRepository] with legacy fallback. */
    val rootFolderUriFlow: Flow<String?> = combine(
        userPreferencesRepository.rootFolderUriFlow,
        legacyDataStore.data.map { prefs ->
            prefs[KEY_ROOT_FOLDER_URI] ?: prefs[KEY_LEGACY_LIBRARY_TREE_URI]
        },
    ) { primaryUri, legacyUri ->
        primaryUri?.takeIf { it.isNotBlank() } ?: legacyUri?.takeIf { it.isNotBlank() }
    }

    /** Alias kept for existing callers; backed by the exact same single `rootFolderUri`. */
    val libraryTreeUriFlow: Flow<String?> get() = rootFolderUriFlow

    val lastSyncTimestampFlow: Flow<Long?> = legacyDataStore.data.map { prefs ->
        prefs[KEY_LAST_SYNC_TIMESTAMP]
    }

    suspend fun getRootFolderUri(): String? = rootFolderUriFlow.first()

    suspend fun getLibraryTreeUri(): String? = getRootFolderUri()

    /**
     * Takes persistable READ + WRITE permission on the chosen SAF root directory immediately
     * after `ActivityResultContracts.OpenDocumentTree()` selection, releases stale permissions
     * from any DIFFERENT old root directory, and saves the unique `rootFolderUri` in
     * [UserPreferencesRepository].
     */
    suspend fun persistRootFolderUri(treeUri: Uri) {
        val resolver = context.contentResolver
        val rwFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        try {
            resolver.takePersistableUriPermission(treeUri, rwFlags)
        } catch (rwEx: SecurityException) {
            Log.w(TAG, "RW persistable permission refused for $treeUri, retrying READ-only", rwEx)
            try {
                resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (readEx: SecurityException) {
                // Some OEM providers return a tree URI that is already persisted or grant session access;
                // never block saving if the URI is already persisted or readable in the current session.
                Log.w(TAG, "READ persistable permission threw for $treeUri (checking existing/session access)", readEx)
            }
        }

        // Release stale persisted permissions ONLY for strictly DIFFERENT folders
        // (normalized to prevent percent-encoding case differences like %3a vs %3A from revoking the active folder!)
        val activeKey = normalizeTreeUriKey(treeUri.toString())
        for (perm in resolver.persistedUriPermissions) {
            val permKey = normalizeTreeUriKey(perm.uri.toString())
            if (permKey != activeKey) {
                var releaseFlags = 0
                if (perm.isReadPermission) releaseFlags = releaseFlags or Intent.FLAG_GRANT_READ_URI_PERMISSION
                if (perm.isWritePermission) releaseFlags = releaseFlags or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                if (releaseFlags != 0) {
                    runCatching { resolver.releasePersistableUriPermission(perm.uri, releaseFlags) }
                }
            }
        }

        // Persist the unique rootFolderUri in UserPreferencesRepository (single source of truth)
        userPreferencesRepository.setRootFolderUri(treeUri.toString())

        // Clean up legacy duplicate keys so there is only one stored directory
        legacyDataStore.edit { prefs ->
            prefs.remove(KEY_ROOT_FOLDER_URI)
            prefs.remove(KEY_LEGACY_LIBRARY_TREE_URI)
        }
    }

    suspend fun persistLibraryTreeUri(treeUri: Uri) = persistRootFolderUri(treeUri)

    /** Verifies whether Android holds a persisted READ permission matching [treeUri] (encoding-safe). */
    fun hasValidReadPermission(treeUri: Uri): Boolean {
        val targetKey = normalizeTreeUriKey(treeUri.toString())
        return context.contentResolver.persistedUriPermissions.any { perm ->
            perm.isReadPermission && normalizeTreeUriKey(perm.uri.toString()) == targetKey
        }
    }

    suspend fun hasWritePermissionForLibraryTree(): Boolean {
        val uriStr = getRootFolderUri() ?: return false
        val targetKey = normalizeTreeUriKey(uriStr)
        return context.contentResolver.persistedUriPermissions.any { perm ->
            perm.isWritePermission && normalizeTreeUriKey(perm.uri.toString()) == targetKey
        }
    }

    suspend fun recordSyncCompleted(timestampMillis: Long = System.currentTimeMillis()) {
        legacyDataStore.edit { prefs ->
            prefs[KEY_LAST_SYNC_TIMESTAMP] = timestampMillis
        }
    }

    companion object {
        private const val TAG = "LibraryPrefsRepo"
        private val KEY_ROOT_FOLDER_URI = stringPreferencesKey("root_folder_uri")
        private val KEY_LEGACY_LIBRARY_TREE_URI = stringPreferencesKey("library_tree_uri")
        private val KEY_LAST_SYNC_TIMESTAMP = longPreferencesKey("last_sync_timestamp")

        /**
         * Normalizes a SAF URI string so percent-encoding hex case differences (`%3a` vs `%3A`)
         * and trailing slashes compare equal reliably across OEM Android DocumentsUI providers.
         */
        internal fun normalizeTreeUriKey(rawUri: String): String {
            val decoded = runCatching {
                java.net.URLDecoder.decode(rawUri.replace("+", "%2B"), Charsets.UTF_8.name())
            }.getOrDefault(rawUri)
            return decoded.trimEnd('/')
        }
    }
}
