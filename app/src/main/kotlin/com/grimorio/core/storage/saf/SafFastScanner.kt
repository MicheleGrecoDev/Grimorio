package com.grimorio.core.storage.saf

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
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

/**
 * High-performance recursive SAF scanner.
 *
 * ARCHITECTURAL CONSTRAINTS:
 * 1. Strictly avoids `DocumentFile.listFiles()` — queries [android.content.ContentResolver] directly
 *    via [DocumentsContract.buildChildDocumentsUriUsingTree].
 * 2. Matches book files strictly by case-insensitive `DISPLAY_NAME` extension
 *    (`.cbz`, `.zip`, `.pdf`, `.epub`, `.cbr`) — NEVER filters files by `MIME_TYPE`.
 */
class SafFastScanner(
    private val context: Context,
) {

    suspend fun scanLibraryTree(treeUri: Uri): List<ScannedSafDocument> =
        scanLibraryTreeWithCovers(treeUri).documents

    suspend fun scanLibraryTreeWithCovers(treeUri: Uri): SafTreeScanResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val results = ArrayList<ScannedSafDocument>(256)
        val folderCovers = LinkedHashMap<String, Uri>()

        // Iterative queue of (documentId, relativeFolderPath) to prevent recursion stack overflow
        val dirQueue = ArrayDeque<Pair<String, String>>()
        dirQueue.addLast(rootDocId to "")

        while (dirQueue.isNotEmpty()) {
            coroutineContext.ensureActive()
            val (currentDocId, relativePath) = dirQueue.removeFirst()

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                currentDocId,
            )

            runCatching {
                resolver.query(childrenUri, PROJECTION, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    if (idCol < 0 || nameCol < 0) return@use

                    while (cursor.moveToNext()) {
                        val docId = cursor.getString(idCol) ?: continue
                        val displayName = cursor.getString(nameCol)?.trim() ?: continue
                        if (displayName.isEmpty() || displayName.startsWith('.')) continue

                        val mimeType = if (mimeCol >= 0 && !cursor.isNull(mimeCol)) {
                            cursor.getString(mimeCol).orEmpty()
                        } else {
                            ""
                        }

                        // MIME_TYPE_DIR is checked exclusively to traverse subdirectories recursively
                        if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                            val childPath = if (relativePath.isEmpty()) {
                                displayName
                            } else {
                                "$relativePath/$displayName"
                            }
                            dirQueue.addLast(docId to childPath)
                        } else if (isExternalFolderCoverName(displayName)) {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            val isCoverPreferred = displayName.startsWith("cover.", ignoreCase = true)
                            if (isCoverPreferred || relativePath !in folderCovers) {
                                folderCovers[relativePath] = docUri
                            }
                        } else {
                            // Filter files strictly by DISPLAY_NAME extension (.cbz, .zip, .pdf, .epub, .cbr)
                            val format = BookFormat.fromFileName(displayName) ?: continue
                            val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                            val lastModified = if (modCol >= 0 && !cursor.isNull(modCol)) cursor.getLong(modCol) else 0L
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

                            results.add(
                                ScannedSafDocument(
                                    uri = docUri,
                                    uriString = docUri.toString(),
                                    fileName = displayName,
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
        }

        SafTreeScanResult(
            documents = results,
            folderCoverUris = folderCovers,
        )
    }

    private fun isExternalFolderCoverName(displayName: String): Boolean =
        displayName.lowercase() in EXTERNAL_FOLDER_COVER_NAMES

    companion object {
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
