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
 * ARCHITECTURAL CONSTRAINT: Strictly avoids `DocumentFile.listFiles()` (which triggers N+1 IPC
 * Binder roundtrips per file). Queries [android.content.ContentResolver] directly via
 * [DocumentsContract.buildChildDocumentsUriUsingTree] fetching all metadata columns in bulk.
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
                    val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                    val modCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        val docId = cursor.getString(idCol) ?: continue
                        val displayName = cursor.getString(nameCol) ?: continue

                        // Skip hidden/system dotfiles and folders (.Trash, .thumbnails, .DS_Store)
                        if (displayName.startsWith('.')) continue

                        val mimeType = cursor.getString(mimeCol).orEmpty()

                        if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                            val childPath = if (relativePath.isEmpty()) {
                                displayName
                            } else {
                                "$relativePath/$displayName"
                            }
                            dirQueue.addLast(docId to childPath)
                        } else if (isExternalFolderCoverName(displayName)) {
                            // Prefer cover.* over folder.* when both exist in the same subfolder
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            val isCoverPreferred = displayName.startsWith("cover.", ignoreCase = true)
                            if (isCoverPreferred || relativePath !in folderCovers) {
                                folderCovers[relativePath] = docUri
                            }
                        } else {
                            val format = resolveBookFormat(displayName, mimeType) ?: continue
                            val size = if (cursor.isNull(sizeCol)) 0L else cursor.getLong(sizeCol)
                            val lastModified = if (cursor.isNull(modCol)) 0L else cursor.getLong(modCol)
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

    private fun resolveBookFormat(displayName: String, mimeType: String): BookFormat? {
        BookFormat.fromFileName(displayName)?.let { return it }
        return when (mimeType.lowercase()) {
            "application/pdf" -> BookFormat.PDF
            "application/epub+zip" -> BookFormat.EPUB
            "application/vnd.comicbook+zip", "application/x-cbz" -> BookFormat.CBZ
            "application/zip" -> BookFormat.ZIP
            else -> null
        }
    }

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
