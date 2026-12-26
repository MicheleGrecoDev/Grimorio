package com.grimorio.core.model.util

import android.net.Uri
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Formats Android SAF tree URIs into clean, human-readable storage paths such as
 * `Archivio interno / Grimorio` or `Scheda SD (1A2B-3C4D) / Manga`.
 */
object SafPathFormatter {

    fun toReadableTreePath(treeUriString: String?): String {
        if (treeUriString.isNullOrBlank()) return "Nessuna cartella selezionata"

        val treeDocId = extractTreeDocumentId(treeUriString)
        if (treeDocId.isNullOrBlank()) {
            return decodeUrlComponent(treeUriString).substringAfterLast('/')
                .ifBlank { "Cartella selezionata" }
        }

        val colonIndex = treeDocId.indexOf(':')
        if (colonIndex < 0) {
            return when (treeDocId.lowercase()) {
                "downloads", "raw" -> "Download"
                "home" -> "Documenti"
                else -> treeDocId.replace('/', ' ')
            }
        }

        val volume = treeDocId.substring(0, colonIndex)
        val relPath = treeDocId.substring(colonIndex + 1)
            .trim('/')
            .split('/')
            .filter { it.isNotBlank() }
            .joinToString(" / ")

        val volumeLabel = when {
            volume.equals("primary", ignoreCase = true) -> "Archivio interno"
            volume.equals("home", ignoreCase = true) -> "Documenti"
            volume.equals("downloads", ignoreCase = true) -> "Download"
            else -> "Scheda SD ($volume)"
        }

        return if (relPath.isEmpty()) {
            volumeLabel
        } else {
            "$volumeLabel / $relPath"
        }
    }

    private fun extractTreeDocumentId(uriString: String): String? {
        val rawTreeSegment = runCatching {
            val parsed = Uri.parse(uriString)
            val segments = parsed.pathSegments
            val treeIdx = segments.indexOf("tree")
            if (treeIdx >= 0 && treeIdx + 1 < segments.size) {
                segments[treeIdx + 1]
            } else {
                null
            }
        }.getOrNull()

        if (!rawTreeSegment.isNullOrBlank()) return rawTreeSegment

        val marker = "/tree/"
        val pos = uriString.indexOf(marker)
        if (pos < 0) return null
        val after = uriString.substring(pos + marker.length).substringBefore('/')
        return decodeUrlComponent(after)
    }

    private fun decodeUrlComponent(raw: String): String = runCatching {
        URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8.name())
    }.getOrDefault(raw)
}
