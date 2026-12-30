package com.grimorio.core.storage.saf

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.grimorio.core.model.BookFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

data class ScannedSafDocument(
    val uri: Uri,
    val uriString: String,
    val fileName: String,
    val fileSize: Long,
    val lastModified: Long,
    val format: BookFormat,
    val folderPath: String,
)

data class SafTreeScanResult(
    val documents: List<ScannedSafDocument>,
    val folderCoverUris: Map<String, Uri>,
)

class SafPermissionException(message: String, cause: Throwable? = null) : SecurityException(message, cause)

/**
 * High-performance recursive SAF scanner.
 *
 * ARCHITECTURAL CONSTRAINTS:
 * 1. Strictly avoids `DocumentFile.listFiles()` — queries [android.content.ContentResolver] directly
 *    via [DocumentsContract.buildChildDocumentsUriUsingTree].
 * 2. Matches book files STRICTLY by case-insensitive filename extension
 *    (`.cbz`, `.zip`, `.cbr`, `.cb7`, `.pdf`, `.epub`, `.mobi`, `.azw3`) — NEVER filters files by `MIME_TYPE`.
 * 3. Propagates root-level permission/query failures instead of silently returning an empty list
 *    (preventing accidental DB wipes when Android revokes SAF permissions).
 */
class SafFastScanner(
    private val context: Context,
) {

    suspend fun scanLibraryTree(treeUri: Uri): List<ScannedSafDocument> =
        scanLibraryTreeWithCovers(treeUri).documents

    suspend fun scanLibraryTreeWithCovers(treeUri: Uri): SafTreeScanResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val rootDocId = try {
            if (DocumentsContract.isDocumentUri(context, treeUri)) {
                DocumentsContract.getDocumentId(treeUri)
            } else {
                DocumentsContract.getTreeDocumentId(treeUri)
            }
        } catch (t: Throwable) {
            throw SafPermissionException(
                "URI della cartella libreria non valido. Seleziona nuovamente la cartella.",
                t,
            )
        }

        val results = ArrayList<ScannedSafDocument>(256)
        val folderCovers = LinkedHashMap<String, Uri>()
        val visitedDirIds = HashSet<String>(64)

        // Iterative queue of (documentId, relativeFolderPath) to prevent recursion stack overflow
        val dirQueue = ArrayDeque<Pair<String, String>>()
        dirQueue.addLast(rootDocId to "")
        visitedDirIds.add(rootDocId)

        while (dirQueue.isNotEmpty()) {
            coroutineContext.ensureActive()
            val (currentDocId, relativePath) = dirQueue.removeFirst()
            val isRoot = relativePath.isEmpty() && currentDocId == rootDocId

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                currentDocId,
            )

            val cursor = queryChildrenWithFallback(resolver, childrenUri, isRoot = isRoot)
            if (cursor == null) {
                if (isRoot) {
                    throw SafPermissionException(
                        "Impossibile leggere il contenuto della cartella selezionata. Riconferma l'accesso alla cartella libreria.",
                    )
                }
                continue
            }

            cursor.use { c ->
                val idCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modCol = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                if (idCol < 0) return@use

                while (c.moveToNext()) {
                    val docId = c.getString(idCol) ?: continue
                    val rawDisplayName = if (nameCol >= 0 && !c.isNull(nameCol)) {
                        c.getString(nameCol)?.trim().orEmpty()
                    } else {
                        ""
                    }
                    val docIdName = docId.substringAfterLast('/').substringAfterLast(':').trim()
                    val displayName = rawDisplayName.ifEmpty { docIdName }
                    if (displayName.isEmpty() || displayName.startsWith('.')) continue

                    val mimeType = if (mimeCol >= 0 && !c.isNull(mimeCol)) {
                        c.getString(mimeCol).orEmpty().trim()
                    } else {
                        ""
                    }

                    // MIME_TYPE_DIR is checked to traverse subdirectories recursively
                    if (mimeType.equals(DocumentsContract.Document.MIME_TYPE_DIR, ignoreCase = true)) {
                        if (visitedDirIds.add(docId)) {
                            val childPath = if (relativePath.isEmpty()) {
                                displayName
                            } else {
                                "$relativePath/$displayName"
                            }
                            dirQueue.addLast(docId to childPath)
                        }
                    } else if (isExternalFolderCoverName(displayName) || isExternalFolderCoverName(docIdName)) {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        val isCoverPreferred = displayName.startsWith("cover.", ignoreCase = true)
                        if (isCoverPreferred || relativePath !in folderCovers) {
                            folderCovers[relativePath] = docUri
                        }
                    } else {
                        // Match strictly by case-insensitive filename extension FIRST (.cbz, .zip, .cbr, .pdf, .epub)
                        // so application/octet-stream or wrong MIME types are never skipped;
                        // fall back to explicit book MIME types only if a provider stripped extensions from both name and docId.
                        val formatByDisplay = BookFormat.fromFileName(displayName)
                        val formatByDocId = if (formatByDisplay == null) BookFormat.fromFileName(docIdName) else null
                        val format = formatByDisplay
                            ?: formatByDocId
                            ?: BookFormat.fromExplicitMimeType(mimeType)
                            ?: continue

                        val effectiveFileName = when {
                            formatByDisplay != null -> displayName
                            formatByDocId != null -> docIdName
                            else -> displayName
                        }

                        val size = if (sizeCol >= 0 && !c.isNull(sizeCol)) c.getLong(sizeCol) else 0L
                        val lastModified = if (modCol >= 0 && !c.isNull(modCol)) c.getLong(modCol) else 0L
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

                        results.add(
                            ScannedSafDocument(
                                uri = docUri,
                                uriString = docUri.toString(),
                                fileName = effectiveFileName,
                                fileSize = size,
                                lastModified = lastModified,
                                format = format,
                                folderPath = relativePath,
                            ),
                        )
                    }
                }
            }
        }

        Log.i(TAG, "SAF scan completed for $treeUri: discovered ${results.size} book files across ${visitedDirIds.size} folders")

        SafTreeScanResult(
            documents = results,
            folderCoverUris = folderCovers,
        )
    }

    private fun queryChildrenWithFallback(
        resolver: android.content.ContentResolver,
        childrenUri: Uri,
        isRoot: Boolean,
    ): Cursor? {
        return try {
            resolver.query(childrenUri, PROJECTION, null, null, null)
                ?: resolver.query(childrenUri, null, null, null, null)
        } catch (se: SecurityException) {
            Log.e(TAG, "SAF SecurityException querying $childrenUri (isRoot=$isRoot)", se)
            if (isRoot) {
                throw SafPermissionException(
                    "Permesso di accesso alla cartella mancante o revocato da Android. Seleziona nuovamente la cartella libreria.",
                    se,
                )
            }
            null
        } catch (t: Throwable) {
            Log.w(TAG, "SAF query with projection failed for $childrenUri, retrying with null projection", t)
            try {
                resolver.query(childrenUri, null, null, null, null)
            } catch (se2: SecurityException) {
                if (isRoot) {
                    throw SafPermissionException(
                        "Permesso di accesso alla cartella mancante o revocato da Android.",
                        se2,
                    )
                }
                null
            } catch (t2: Throwable) {
                Log.e(TAG, "SAF fallback query failed for $childrenUri", t2)
                if (isRoot) {
                    throw SafPermissionException(
                        "Errore durante la lettura della cartella selezionata: ${t2.localizedMessage ?: "accesso negato"}",
                        t2,
                    )
                }
                null
            }
        }
    }

    private fun isExternalFolderCoverName(displayName: String): Boolean =
        displayName.lowercase() in EXTERNAL_FOLDER_COVER_NAMES

    companion object {
        private const val TAG = "SafFastScanner"

        private val EXTERNAL_FOLDER_COVER_NAMES = setOf(
            "cover.jpg",
            "cover.jpeg",
            "cover.png",
            "cover.webp",
            "folder.jpg",
            "folder.jpeg",
            "folder.png",
            "folder.webp",
        )

        private val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
    }
}
