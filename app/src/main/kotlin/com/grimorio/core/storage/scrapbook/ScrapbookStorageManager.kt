package com.grimorio.core.storage.scrapbook

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Manages private local image captures for the Grimorio Scrapbook (`filesDir/scrapbook`)
 * and on-demand PNG export/share intents (`cacheDir/exports`) without touching original SAF files.
 */
class ScrapbookStorageManager(
    private val context: Context,
) {
    val scrapbookDir: File by lazy {
        File(context.filesDir, SCRAPBOOK_DIR_NAME).apply { mkdirs() }
    }

    private val exportsDir: File by lazy {
        File(context.cacheDir, EXPORTS_DIR_NAME).apply { mkdirs() }
    }

    suspend fun saveScrapbookBitmap(
        itemId: Long,
        pageIndex: Int,
        bitmap: Bitmap,
    ): String = withContext(Dispatchers.IO) {
        val fileName = "scrap_${itemId}_p${pageIndex + 1}_${System.currentTimeMillis()}.webp"
        val targetFile = File(scrapbookDir, fileName)
        FileOutputStream(targetFile).use { out ->
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            bitmap.compress(format, 90, out)
            out.flush()
        }
        targetFile.absolutePath
    }

    suspend fun deleteScrapbookImage(imageCachePath: String?) = withContext(Dispatchers.IO) {
        if (imageCachePath.isNullOrBlank()) return@withContext
        val file = File(imageCachePath)
        if (file.parentFile == scrapbookDir && file.exists()) {
            file.delete()
        }
    }

    /**
     * Converts a cached Scrapbook image to a universally compatible `.png` in `cacheDir/exports/`
     * and builds a secure `ACTION_SEND` share intent via `FileProvider`.
     */
    suspend fun buildExportShareIntent(
        imageCachePath: String,
        bookTitle: String,
        pageIndex: Int,
        note: String?,
    ): Intent? = withContext(Dispatchers.IO) {
        val src = File(imageCachePath)
        if (!src.exists()) return@withContext null

        // Clean older temp export files
        exportsDir.listFiles()?.forEach { runCatching { it.delete() } }

        val decoded = BitmapFactory.decodeFile(src.absolutePath) ?: return@withContext null
        val safeTitle = bookTitle.replace(Regex("""[^A-Za-z0-9_-]"""), "_").take(32).ifBlank { "grimorio" }
        val exportFile = File(exportsDir, "${safeTitle}_pag_${pageIndex + 1}.png")
        try {
            FileOutputStream(exportFile).use { out ->
                decoded.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
            }
        } finally {
            decoded.recycle()
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            exportFile,
        )
        val caption = buildString {
            append("$bookTitle — Pagina ${pageIndex + 1}")
            if (!note.isNullOrBlank()) {
                append("\n")
                append(note.trim())
            }
        }

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, caption)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intent.createChooser(sendIntent, "Esporta ritaglio Scrapbook")
    }

    companion object {
        const val SCRAPBOOK_DIR_NAME = "scrapbook"
        private const val EXPORTS_DIR_NAME = "exports"
    }
}
