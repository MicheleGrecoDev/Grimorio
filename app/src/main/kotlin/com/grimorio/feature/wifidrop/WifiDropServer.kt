package com.grimorio.feature.wifidrop

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.grimorio.core.model.BookFormat
import com.grimorio.core.storage.sync.LibrarySyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Collections

data class DroppedFileProgress(
    val fileName: String,
    val folderPath: String,
    val receivedBytes: Long,
    val totalBytes: Long,
    val completed: Boolean = false,
    val error: String? = null,
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (receivedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Lightweight, zero-dependency local LAN HTTP server for **Grimorio Wi-Fi Drop**.
 *
 * Security & Privacy Invariants:
 * 1. Binds ONLY while the Wi-Fi Drop screen is visible (`stop()` closes [ServerSocket] immediately on `ON_STOP`).
 * 2. Accepts connections strictly from private/site-local LAN peers (`192.168.x.x`, `10.x.x.x`, `172.16-31.x.x`).
 * 3. Streams uploaded `.cbz` / `.zip` / `.pdf` / `.epub` files directly into SAF via [DocumentsContract.createDocument]
 *    with automatic filename deduplication so existing user files are NEVER overwritten or modified.
 */
class WifiDropServer(
    private val context: Context,
    private val treeUriProvider: suspend () -> Uri?,
    private val foldersProvider: suspend () -> List<String>,
    private val syncScheduler: LibrarySyncScheduler,
    private val onTransferUpdate: (DroppedFileProgress) -> Unit,
) {
    private var serverSocket: ServerSocket? = null
    private var serverScope: CoroutineScope? = null
    private var acceptJob: Job? = null

    val isRunning: Boolean
        get() = serverSocket?.isClosed == false

    fun start(): Result<String> = runCatching {
        stop()

        val lanAddress = findSiteLocalIpv4Address()
            ?: throw IllegalStateException("Nessuna rete Wi-Fi / LAN locale rilevata. Connettiti al Wi-Fi.")

        var boundSocket: ServerSocket? = null
        var chosenPort = 8080
        for (port in 8080..8095) {
            val attempt = runCatching {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(lanAddress, port), 16)
                }
            }.getOrNull()
            if (attempt != null) {
                boundSocket = attempt
                chosenPort = port
                break
            }
        }

        val activeSocket = boundSocket
            ?: throw IllegalStateException("Impossibile aprire una porta locale (8080-8095) sulla rete LAN.")

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        serverSocket = activeSocket
        serverScope = scope

        acceptJob = scope.launch {
            while (isActive && !activeSocket.isClosed) {
                val client = runCatching { activeSocket.accept() }.getOrNull() ?: break
                launch {
                    handleClientConnection(client)
                }
            }
        }

        "http://${lanAddress.hostAddress}:$chosenPort"
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverScope?.cancel()
        serverScope = null
    }

    private suspend fun handleClientConnection(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 30_000
            val remote = client.inetAddress
            if (remote != null && !remote.isSiteLocalAddress && !remote.isLoopbackAddress) {
                return
            }

            val input = BufferedInputStream(client.getInputStream(), 32 * 1024)
            val output = BufferedOutputStream(client.getOutputStream(), 16 * 1024)

            val requestLine = readAsciiLine(input) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val fullTarget = parts[1]

            val headers = LinkedHashMap<String, String>()
            while (true) {
                val headerLine = readAsciiLine(input) ?: break
                if (headerLine.isEmpty()) break
                val colon = headerLine.indexOf(':')
                if (colon > 0) {
                    headers[headerLine.substring(0, colon).trim().lowercase()] =
                        headerLine.substring(colon + 1).trim()
                }
            }

            val path = fullTarget.substringBefore('?')
            val query = fullTarget.substringAfter('?', missingDelimiterValue = "")

            when {
                method == "GET" && (path == "/" || path == "/index.html") -> {
                    val htmlBytes = context.assets.open("wifidrop/index.html").use { it.readBytes() }
                    writeHttpResponse(output, 200, "OK", "text/html; charset=utf-8", htmlBytes)
                }
                method == "GET" && path == "/api/folders" -> {
                    val folders = foldersProvider()
                    val jsonBytes = Json.encodeToString(folders).toByteArray(Charsets.UTF_8)
                    writeHttpResponse(output, 200, "OK", "application/json; charset=utf-8", jsonBytes)
                }
                (method == "PUT" || method == "POST") && path == "/api/upload" -> {
                    handleStreamingSafUpload(
                        query = query,
                        contentLength = headers["content-length"]?.toLongOrNull() ?: -1L,
                        bodyStream = input,
                        output = output,
                    )
                }
                else -> {
                    writeHttpResponse(
                        output,
                        404,
                        "Not Found",
                        "text/plain; charset=utf-8",
                        "Risorsa non trovata".toByteArray(Charsets.UTF_8),
                    )
                }
            }
        }
    }

    private suspend fun handleStreamingSafUpload(
        query: String,
        contentLength: Long,
        bodyStream: InputStream,
        output: BufferedOutputStream,
    ) {
        val params = parseQueryParams(query)
        val rawName = sanitizeFileName(params["name"].orEmpty())
        val folderPath = sanitizeFolderPath(params["folder"].orEmpty())

        val format = BookFormat.fromFileName(rawName)
        if (rawName.isBlank() || format == null) {
            writeHttpResponse(
                output,
                400,
                "Bad Request",
                "text/plain; charset=utf-8",
                "Formato non supportato (ammessi: CBZ, ZIP, PDF, EPUB)".toByteArray(Charsets.UTF_8),
            )
            return
        }

        if (contentLength <= 0L) {
            writeHttpResponse(
                output,
                411,
                "Length Required",
                "text/plain; charset=utf-8",
                "Content-Length mancante o file vuoto".toByteArray(Charsets.UTF_8),
            )
            return
        }

        val treeUri = treeUriProvider()
        if (treeUri == null) {
            writeHttpResponse(
                output,
                503,
                "Service Unavailable",
                "text/plain; charset=utf-8",
                "Cartella libreria SAF non configurata".toByteArray(Charsets.UTF_8),
            )
            return
        }

        var createdDocUri: Uri? = null
        val uploadResult = runCatching {
            val resolver = context.contentResolver
            val targetParentDocUri = resolveOrCreateSubfolderUri(treeUri, folderPath)
            val parentDocId = DocumentsContract.getDocumentId(targetParentDocUri)
            val nonCollidingName = deduplicateFileNameInFolder(treeUri, parentDocId, rawName)

            val docUri = DocumentsContract.createDocument(
                resolver,
                targetParentDocUri,
                mimeTypeForFormat(format),
                nonCollidingName,
            ) ?: throw IllegalStateException("Permesso di scrittura SAF mancante sulla cartella libreria")
            createdDocUri = docUri

            onTransferUpdate(
                DroppedFileProgress(
                    fileName = nonCollidingName,
                    folderPath = folderPath,
                    receivedBytes = 0L,
                    totalBytes = contentLength,
                ),
            )

            val outStream = resolver.openOutputStream(docUri)
                ?: throw IllegalStateException("Impossibile aprire lo stream di scrittura SAF")

            outStream.use { safOut ->
                val buffer = ByteArray(64 * 1024)
                var remaining = contentLength
                var received = 0L
                var lastReportedPct = -1

                while (remaining > 0L) {
                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                    val read = bodyStream.read(buffer, 0, toRead)
                    if (read < 0) {
                        throw IllegalStateException("Connessione interrotta prima del completamento")
                    }
                    if (read == 0) continue
                    safOut.write(buffer, 0, read)
                    remaining -= read
                    received += read

                    val pct = ((received * 100L) / contentLength).toInt()
                    if (pct != lastReportedPct) {
                        lastReportedPct = pct
                        onTransferUpdate(
                            DroppedFileProgress(
                                fileName = nonCollidingName,
                                folderPath = folderPath,
                                receivedBytes = received,
                                totalBytes = contentLength,
                            ),
                        )
                    }
                }
                safOut.flush()
            }

            onTransferUpdate(
                DroppedFileProgress(
                    fileName = nonCollidingName,
                    folderPath = folderPath,
                    receivedBytes = contentLength,
                    totalBytes = contentLength,
                    completed = true,
                ),
            )

            syncScheduler.enqueueImmediateSync(treeUri = treeUri, replaceExisting = true)
            nonCollidingName
        }

        uploadResult.onSuccess { savedName ->
            writeHttpResponse(
                output,
                201,
                "Created",
                "text/plain; charset=utf-8",
                savedName.toByteArray(Charsets.UTF_8),
            )
        }.onFailure { err ->
            // Clean up incomplete newly-created document if transfer aborted mid-stream
            createdDocUri?.let { partialUri ->
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, partialUri) }
            }
            onTransferUpdate(
                DroppedFileProgress(
                    fileName = rawName,
                    folderPath = folderPath,
                    receivedBytes = 0L,
                    totalBytes = contentLength,
                    error = err.localizedMessage ?: "Errore scrittura SAF",
                ),
            )
            writeHttpResponse(
                output,
                500,
                "Internal Server Error",
                "text/plain; charset=utf-8",
                (err.localizedMessage ?: "Errore durante il salvataggio SAF").toByteArray(Charsets.UTF_8),
            )
        }
    }

    private fun resolveOrCreateSubfolderUri(treeUri: Uri, relativeFolderPath: String): Uri {
        val resolver = context.contentResolver
        var currentDocId = DocumentsContract.getTreeDocumentId(treeUri)
        var currentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDocId)

        if (relativeFolderPath.isBlank()) return currentDocUri

        val segments = relativeFolderPath.split('/').filter { it.isNotBlank() }
        for (segment in segments) {
            val existingChildId = findChildDirectoryId(treeUri, currentDocId, segment)
            if (existingChildId != null) {
                currentDocId = existingChildId
                currentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDocId)
            } else {
                val createdDirUri = DocumentsContract.createDocument(
                    resolver,
                    currentDocUri,
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    segment,
                ) ?: throw IllegalStateException("Impossibile creare la sottocartella '$segment'")
                currentDocId = DocumentsContract.getDocumentId(createdDirUri)
                currentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDocId)
            }
        }
        return currentDocUri
    }

    private fun findChildDirectoryId(treeUri: Uri, parentDocId: String, targetName: String): String? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val proj = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        context.contentResolver.query(childrenUri, proj, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                val mime = c.getString(2).orEmpty()
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR && name.equals(targetName, ignoreCase = true)) {
                    return id
                }
            }
        }
        return null
    }

    private fun deduplicateFileNameInFolder(treeUri: Uri, parentDocId: String, desiredName: String): String {
        val existingNames = HashSet<String>()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val proj = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        runCatching {
            context.contentResolver.query(childrenUri, proj, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    c.getString(0)?.lowercase()?.let { existingNames.add(it) }
                }
            }
        }

        if (desiredName.lowercase() !in existingNames) return desiredName

        val base = desiredName.substringBeforeLast('.', desiredName)
        val ext = desiredName.substringAfterLast('.', "")
        var counter = 1
        while (counter < 1000) {
            val candidate = if (ext.isNotEmpty()) "$base ($counter).$ext" else "$base ($counter)"
            if (candidate.lowercase() !in existingNames) return candidate
            counter++
        }
        return "${System.currentTimeMillis()}_$desiredName"
    }

    private fun mimeTypeForFormat(format: BookFormat): String = when (format) {
        BookFormat.CBZ -> "application/vnd.comicbook+zip"
        BookFormat.CBR -> "application/vnd.comicbook-rar"
        BookFormat.ZIP -> "application/zip"
        BookFormat.PDF -> "application/pdf"
        BookFormat.EPUB -> "application/epub+zip"
    }

    private fun readAsciiLine(input: InputStream): String? {
        val baos = ByteArrayOutputStream(128)
        while (true) {
            val b = input.read()
            if (b < 0) return if (baos.size() == 0) null else baos.toString(Charsets.ISO_8859_1.name())
            if (b == '\n'.code) break
            if (b != '\r'.code) baos.write(b)
            if (baos.size() > 8192) break
        }
        return baos.toString(Charsets.ISO_8859_1.name())
    }

    private fun writeHttpResponse(
        output: BufferedOutputStream,
        code: Int,
        reason: String,
        contentType: String,
        body: ByteArray,
    ) {
        val headers = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        output.write(headers.toByteArray(Charsets.ISO_8859_1))
        output.write(body)
        output.flush()
    }

    companion object {
        fun findSiteLocalIpv4Address(): InetAddress? {
            val interfaces = runCatching { Collections.list(NetworkInterface.getNetworkInterfaces()) }
                .getOrDefault(emptyList())
            val candidates = ArrayList<Pair<Int, InetAddress>>()
            for (nif in interfaces) {
                val up = runCatching { nif.isUp && !nif.isLoopback }.getOrDefault(false)
                if (!up) continue
                val name = nif.name.lowercase()
                // Prefer wlan / ap / eth interfaces over virtual cellular/tun bridges
                val priority = when {
                    name.startsWith("wlan") || name.startsWith("en") || name.startsWith("ap") -> 0
                    name.startsWith("eth") -> 1
                    name.startsWith("tun") || name.startsWith("rmnet") -> 3
                    else -> 2
                }
                for (addr in Collections.list(nif.inetAddresses)) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        candidates.add(priority to addr)
                    }
                }
            }
            return candidates.minByOrNull { it.first }?.second
        }

        internal fun parseQueryParams(query: String): Map<String, String> {
            if (query.isBlank()) return emptyMap()
            return query.split('&').mapNotNull { pair ->
                val eq = pair.indexOf('=')
                if (eq <= 0) null
                else {
                    val k = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8.name())
                    val v = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8.name())
                    k to v
                }
            }.toMap()
        }

        internal fun sanitizeFileName(raw: String): String =
            raw.substringAfterLast('/').substringAfterLast('\\')
                .replace(Regex("""[\x00-\x1F<>:"|?*]"""), "_")
                .trim()
                .trimStart('.')

        internal fun sanitizeFolderPath(raw: String): String =
            raw.replace('\\', '/')
                .split('/')
                .map { seg -> seg.replace(Regex("""[\x00-\x1F<>:"|?*]"""), "_").trim() }
                .filter { it.isNotEmpty() && it != "." && it != ".." && !it.startsWith('.') }
                .joinToString("/")
    }
}
