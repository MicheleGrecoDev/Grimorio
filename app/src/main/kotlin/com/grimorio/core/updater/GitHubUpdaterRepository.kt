package com.grimorio.core.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.grimorio.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.coroutineContext

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String,
    @SerialName("name") val name: String? = null,
    @SerialName("body") val body: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    @SerialName("prerelease") val prerelease: Boolean = false,
    @SerialName("assets") val assets: List<GitHubAssetDto> = emptyList(),
)

@Serializable
data class GitHubAssetDto(
    @SerialName("name") val name: String,
    @SerialName("browser_download_url") val browserDownloadUrl: String,
    @SerialName("size") val size: Long = 0L,
    @SerialName("content_type") val contentType: String? = null,
)

data class AvailableUpdateInfo(
    val versionTag: String,
    val parsedVersion: SemanticVersion,
    val releaseTitle: String,
    val changelogMarkdown: String,
    val apkAssetName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val matchedAbiLabel: String,
)

data class DownloadProgress(
    val fraction: Float,
    val downloadedBytes: Long,
    val totalBytes: Long,
)

sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class UpdateAvailable(val info: AvailableUpdateInfo) : UpdateCheckResult
    data class Error(val userMessage: String) : UpdateCheckResult
}

sealed interface ApkInstallAction {
    data class LaunchInstaller(val intent: Intent) : ApkInstallAction
    data class RequestUnknownSourcesPermission(val settingsIntent: Intent) : ApkInstallAction
}

/**
 * 100% manual, on-demand GitHub Releases updater using lightweight [HttpsURLConnection].
 * Never performs background or startup network requests.
 */
class GitHubUpdaterRepository(
    private val context: Context,
    private val owner: String = GITHUB_OWNER,
    private val repo: String = GITHUB_REPO,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val updatesCacheDir: File
        get() = File(context.cacheDir, UPDATES_CACHE_SUBDIR).apply { mkdirs() }

    suspend fun checkForUpdates(
        currentVersionName: String = BuildConfig.VERSION_NAME,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val currentSemVer = SemanticVersion.parseOrNull(currentVersionName)
            ?: SemanticVersion(0, 1, 0)

        val endpoint = "https://api.github.com/repos/$owner/$repo/releases/latest"
        var connection: HttpsURLConnection? = null

        try {
            connection = (URL(endpoint).openConnection() as HttpsURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Grimorio-Android/${BuildConfig.VERSION_NAME}")
            }

            val code = connection.responseCode
            when {
                code == HttpURLConnection.HTTP_OK -> {
                    val payload = connection.inputStream.bufferedReader().use { it.readText() }
                    val release = json.decodeFromString<GitHubReleaseDto>(payload)
                    val remoteSemVer = SemanticVersion.parseOrNull(release.tagName)
                        ?: return@withContext UpdateCheckResult.Error(
                            "Tag di versione GitHub non valido (${release.tagName}).",
                        )

                    if (remoteSemVer <= currentSemVer) {
                        return@withContext UpdateCheckResult.UpToDate(
                            currentVersion = currentSemVer.toString(),
                        )
                    }

                    val (selectedAsset, abiLabel) = selectBestApkAsset(
                        assets = release.assets,
                        supportedAbis = Build.SUPPORTED_ABIS,
                    ) ?: return@withContext UpdateCheckResult.Error(
                        "Trovata la versione ${release.tagName}, ma non contiene alcun pacchetto APK installabile.",
                    )

                    UpdateCheckResult.UpdateAvailable(
                        AvailableUpdateInfo(
                            versionTag = release.tagName.removePrefix("v").removePrefix("V").let { "v$it" },
                            parsedVersion = remoteSemVer,
                            releaseTitle = release.name?.takeIf { it.isNotBlank() } ?: "Grimorio ${release.tagName}",
                            changelogMarkdown = release.body?.takeIf { it.isNotBlank() }
                                ?: "Nessuna nota di rilascio fornita per questa versione.",
                            apkAssetName = selectedAsset.name,
                            apkDownloadUrl = selectedAsset.browserDownloadUrl,
                            apkSizeBytes = selectedAsset.size,
                            matchedAbiLabel = abiLabel,
                        ),
                    )
                }

                code == HttpURLConnection.HTTP_FORBIDDEN || code == 429 -> {
                    val remaining = connection.getHeaderField("X-RateLimit-Remaining")
                    if (remaining == "0" || code == 429) {
                        UpdateCheckResult.Error(
                            "Limite richieste GitHub raggiunto (rate-limit). Riprova tra qualche minuto.",
                        )
                    } else {
                        UpdateCheckResult.Error("Accesso negato alle release GitHub (HTTP $code).")
                    }
                }

                code == HttpURLConnection.HTTP_NOT_FOUND -> {
                    UpdateCheckResult.Error(
                        "Nessuna release pubblicata su GitHub ($owner/$repo).",
                    )
                }

                else -> {
                    UpdateCheckResult.Error(
                        "Risposta imprevista da GitHub (HTTP $code). Riprova più tardi.",
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: UnknownHostException) {
            UpdateCheckResult.Error("Nessuna connessione Internet disponibile.")
        } catch (_: ConnectException) {
            UpdateCheckResult.Error("Impossibile connettersi a GitHub. Verifica la rete.")
        } catch (_: SocketTimeoutException) {
            UpdateCheckResult.Error("Connessione scaduta durante il controllo aggiornamenti.")
        } catch (e: Exception) {
            UpdateCheckResult.Error(
                "Errore durante il controllo aggiornamenti: ${e.localizedMessage ?: "errore sconosciuto"}",
            )
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Downloads the release APK into `cacheDir/updates/` reporting real progress `0f..1f`.
     * Always cleans up partial `.part` files on failure, network interruption, or cancellation.
     */
    suspend fun downloadUpdateApk(
        update: AvailableUpdateInfo,
        onProgress: (DownloadProgress) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        cleanCachedApks()

        val safeFileName = update.apkAssetName.replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            .ifBlank { "grimorio-${update.parsedVersion}.apk" }
        val finalApkFile = File(updatesCacheDir, safeFileName)
        val partialFile = File(updatesCacheDir, "$safeFileName.part")

        var connection: HttpsURLConnection? = null
        try {
            connection = (URL(update.apkDownloadUrl).openConnection() as HttpsURLConnection).apply {
                instanceFollowRedirects = true
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = DOWNLOAD_READ_TIMEOUT_MS
                setRequestProperty("User-Agent", "Grimorio-Android/${BuildConfig.VERSION_NAME}")
            }

            val code = connection.responseCode
            if (code !in 200..299) {
                partialFile.delete()
                return@withContext Result.failure(
                    IOException("Download fallito (HTTP $code)."),
                )
            }

            val headerLength = connection.contentLengthLong
            val expectedTotal = when {
                headerLength > 0L -> headerLength
                update.apkSizeBytes > 0L -> update.apkSizeBytes
                else -> -1L
            }

            onProgress(DownloadProgress(0f, 0L, expectedTotal))

            connection.inputStream.use { input ->
                FileOutputStream(partialFile).use { output ->
                    val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                    var downloaded = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        output.write(buffer, 0, read)
                        downloaded += read
                        val fraction = if (expectedTotal > 0L) {
                            (downloaded.toFloat() / expectedTotal.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        onProgress(DownloadProgress(fraction, downloaded, expectedTotal))
                    }
                    output.flush()
                }
            }

            if (expectedTotal > 0L && partialFile.length() != expectedTotal) {
                partialFile.delete()
                return@withContext Result.failure(
                    IOException("Download interrotto: file APK incompleto."),
                )
            }

            if (finalApkFile.exists()) finalApkFile.delete()
            if (!partialFile.renameTo(finalApkFile)) {
                partialFile.delete()
                return@withContext Result.failure(
                    IOException("Impossibile salvare il pacchetto APK nella cache."),
                )
            }

            onProgress(DownloadProgress(1f, finalApkFile.length(), finalApkFile.length()))
            Result.success(finalApkFile)
        } catch (e: CancellationException) {
            partialFile.delete()
            throw e
        } catch (_: UnknownHostException) {
            partialFile.delete()
            Result.failure(IOException("Connessione persa durante il download."))
        } catch (_: SocketTimeoutException) {
            partialFile.delete()
            Result.failure(IOException("Timeout di rete durante il download dell'APK."))
        } catch (e: Exception) {
            partialFile.delete()
            Result.failure(IOException(e.localizedMessage ?: "Download interrotto."))
        } finally {
            connection?.disconnect()
        }
    }

    fun prepareInstallAction(apkFile: File): ApkInstallAction {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return ApkInstallAction.RequestUnknownSourcesPermission(settingsIntent)
        }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return ApkInstallAction.LaunchInstaller(installIntent)
    }

    fun cleanCachedApks() {
        updatesCacheDir.listFiles()?.forEach { file ->
            runCatching { file.delete() }
        }
    }

    companion object {
        const val GITHUB_OWNER = "MicheleGrecoDev"
        const val GITHUB_REPO = "Grimorio"

        private const val UPDATES_CACHE_SUBDIR = "updates"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 12_000
        private const val DOWNLOAD_READ_TIMEOUT_MS = 20_000
        private const val DOWNLOAD_BUFFER_BYTES = 16 * 1024

        /**
         * Picks the best `.apk` asset matching device [supportedAbis] (e.g. `arm64-v8a` first),
         * falling back to `universal` APK or any single `.apk` asset in the release.
         */
        fun selectBestApkAsset(
            assets: List<GitHubAssetDto>,
            supportedAbis: Array<String>,
        ): Pair<GitHubAssetDto, String>? {
            val apkAssets = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
            if (apkAssets.isEmpty()) return null

            // Prefer arm64-v8a if supported by the device, otherwise respect device ABI priority order
            val orderedAbis = buildList {
                if (supportedAbis.any { it.equals("arm64-v8a", ignoreCase = true) }) {
                    add("arm64-v8a")
                }
                supportedAbis.forEach { abi ->
                    if (none { it.equals(abi, ignoreCase = true) }) add(abi)
                }
            }

            for (abi in orderedAbis) {
                val match = apkAssets.firstOrNull { asset ->
                    asset.name.contains(abi, ignoreCase = true)
                }
                if (match != null) return match to abi
            }

            val universal = apkAssets.firstOrNull { asset ->
                asset.name.contains("universal", ignoreCase = true)
            }
            if (universal != null) return universal to "universal"

            // Fallback to general release APK without conflicting foreign ABI tag
            val knownForeignAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            val generic = apkAssets.firstOrNull { asset ->
                knownForeignAbis.none { abi -> asset.name.contains(abi, ignoreCase = true) }
            } ?: apkAssets.first()

            return generic to "universal"
        }
    }
}
