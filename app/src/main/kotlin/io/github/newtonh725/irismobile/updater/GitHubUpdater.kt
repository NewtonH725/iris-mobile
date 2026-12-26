package io.github.newtonh725.irismobile.updater

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }
}

data class ReleaseInfo(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val checksumDownloadUrl: String,
    val expectedSizeBytes: Long,
    val htmlUrl: String,
    val apkFileName: String = GitHubUpdater.APK_ASSET_NAME,
)

data class ReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long = -1L,
)

data class SelectedReleaseAssets(
    val apkName: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val checksumUrl: String,
)

sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

/**
 * Pure Kotlin + HttpURLConnection GitHub Releases updater with SemVer comparison,
 * 5s check timeout, 64 KB streaming download (120s timeout), and mandatory SHA-256 verification.
 */
object GitHubUpdater {
    const val GITHUB_REPO = "NewtonH725/iris-mobile"
    const val APK_ASSET_NAME = "iris-mobile-release.apk"
    const val CHECKSUM_ASSET_NAME = "iris-mobile-release.apk.sha256"

    private const val CHECK_TIMEOUT_MS = 5_000
    private const val DOWNLOAD_TIMEOUT_MS = 120_000
    private const val STREAM_BUFFER_BYTES = 64 * 1024
    private const val MAX_NOTES_CHARS = 1_200
    private const val MAX_REDIRECTS = 5
    private const val MAX_API_JSON_BYTES = 1 * 1024 * 1024
    private const val MAX_SHA256_BYTES = 4 * 1024
    private const val MAX_APK_BYTES = 200L * 1024L * 1024L

    internal val ALLOWED_DOWNLOAD_HOSTS = setOf(
        "github.com",
        "api.github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )

    private val SHA256_HEX_RE = Regex("^[0-9a-fA-F]{64}$")

    fun isAllowedDownloadUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (!uri.userInfo.isNullOrEmpty()) return false
        val host = uri.host?.lowercase() ?: return false
        return host in ALLOWED_DOWNLOAD_HOSTS
    }

    private fun openValidatedConnection(
        initialUrl: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        userAgent: String,
        acceptHeader: String? = null,
    ): HttpURLConnection {
        var currentUrl = initialUrl.trim()
        for (hop in 0..MAX_REDIRECTS) {
            if (!isAllowedDownloadUrl(currentUrl)) {
                error("URL di aggiornamento non consentito: $currentUrl")
            }
            val parsedUrl = URL(currentUrl)
            val conn = (parsedUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", userAgent)
                if (acceptHeader != null) {
                    setRequestProperty("Accept", acceptHeader)
                }
            }
            val code = conn.responseCode
            if (code in 301..303 || code == 307 || code == 308) {
                val location = conn.getHeaderField("Location")?.trim()
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    error("Redirect HTTP $code privo di header Location")
                }
                currentUrl = URL(parsedUrl, location).toString()
                continue
            }
            return conn
        }
        error("Troppi redirect HTTP durante il download dell'aggiornamento")
    }

    private fun readBoundedUtf8(input: InputStream, maxBytes: Int): String {
        val buffer = ByteArray(8 * 1024)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val n = input.read(buffer)
            if (n <= 0) break
            total += n
            if (total > maxBytes) {
                error("Risposta di rete troppo grande")
            }
            out.write(buffer, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    fun expectedApkAssetName(versionName: String): String {
        val clean = versionName.trim().removePrefix("v").removePrefix("V")
        return if (clean.isBlank()) APK_ASSET_NAME else "iris-mobile-$clean-release.apk"
    }

    fun selectReleaseAssets(
        assets: List<ReleaseAsset>,
        cleanVersion: String,
    ): SelectedReleaseAssets? {
        val validAssets = assets.filter { it.name.isNotBlank() && it.downloadUrl.isNotBlank() }
        val checksumsByName = validAssets
            .filter { it.name.endsWith(".sha256", ignoreCase = true) }
            .associateBy({ it.name }, { it.downloadUrl })

        val apkCandidates = validAssets.filter { asset ->
            asset.name.endsWith(".apk", ignoreCase = true) &&
                !asset.name.contains("-debug", ignoreCase = true) &&
                checksumsByName.containsKey("${asset.name}.sha256")
        }
        if (apkCandidates.isEmpty()) return null

        val clean = cleanVersion.trim().removePrefix("v").removePrefix("V")
        val preferredNames = buildList {
            if (clean.isNotEmpty()) {
                add("iris-mobile-$clean-release.apk")
                add("iris-mobile-v$clean-release.apk")
                add("iris-mobile-$clean.apk")
                add("iris-mobile-v$clean.apk")
            }
        }

        val selected = preferredNames.firstNotNullOfOrNull { target ->
            apkCandidates.firstOrNull { it.name == target }
        } ?: apkCandidates.firstOrNull {
            it.name.startsWith("iris-mobile-", ignoreCase = true) && it.name != APK_ASSET_NAME
        } ?: apkCandidates.firstOrNull {
            it.name == APK_ASSET_NAME
        } ?: apkCandidates.first()

        val checksumUrl = checksumsByName["${selected.name}.sha256"] ?: return null
        return SelectedReleaseAssets(
            apkName = selected.name,
            apkUrl = selected.downloadUrl,
            apkSizeBytes = selected.sizeBytes,
            checksumUrl = checksumUrl,
        )
    }

    fun parseSemVer(raw: String): SemVer? {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
            .trim()
        if (cleaned.isEmpty()) return null
        val parts = cleaned.split('.')
        if (parts.size !in 2..3) return null
        val major = parts[0].toIntOrNull()?.takeIf { it >= 0 } ?: return null
        val minor = parts[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null
        val patch = if (parts.size == 3) {
            parts[2].toIntOrNull()?.takeIf { it >= 0 } ?: return null
        } else {
            0
        }
        return SemVer(major, minor, patch)
    }

    fun isRemoteNewer(currentVersion: String, remoteVersionOrTag: String): Boolean {
        val current = parseSemVer(currentVersion) ?: return false
        val remote = parseSemVer(remoteVersionOrTag) ?: return false
        return remote > current
    }

    fun parseSha256File(content: String): String? {
        val token = content.trim().split(Regex("\\s+")).firstOrNull()?.trim() ?: return null
        return if (SHA256_HEX_RE.matches(token)) token.lowercase() else null
    }

    fun computeSha256(file: File): String? = runCatching {
        if (!file.exists() || !file.isFile) return null
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(STREAM_BUFFER_BYTES)
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        digest.digest().joinToString(separator = "") { b -> "%02x".format(b) }
    }.getOrNull()

    fun verifyFileSha256(file: File, expectedHex: String): Boolean {
        val normalizedExpected = expectedHex.trim().lowercase()
        if (!SHA256_HEX_RE.matches(normalizedExpected)) return false
        val actual = computeSha256(file) ?: return false
        return actual == normalizedExpected
    }

    fun cleanupResidualUpdates(cacheDir: File) {
        runCatching {
            val updatesDir = File(cacheDir, "updates")
            if (updatesDir.exists() && updatesDir.isDirectory) {
                updatesDir.listFiles()?.forEach { it.deleteRecursively() }
            }
        }
    }

    suspend fun checkForUpdates(currentVersion: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        runCatching {
            val conn = openValidatedConnection(
                initialUrl = "https://api.github.com/repos/$GITHUB_REPO/releases/latest",
                connectTimeoutMs = CHECK_TIMEOUT_MS,
                readTimeoutMs = CHECK_TIMEOUT_MS,
                userAgent = "iris-mobile/$currentVersion",
                acceptHeader = "application/vnd.github+json",
            )

            try {
                val code = conn.responseCode
                if (code == 404) {
                    return@withContext UpdateCheckResult.UpToDate(currentVersion)
                }
                if (code !in 200..299) {
                    return@withContext UpdateCheckResult.Error("GitHub API ha risposto HTTP $code")
                }

                val jsonText = conn.inputStream.use { readBoundedUtf8(it, MAX_API_JSON_BYTES) }
                val json = JSONObject(jsonText)
                val tagName = json.optString("tag_name", "").trim()
                if (tagName.isEmpty() || !isRemoteNewer(currentVersion, tagName)) {
                    return@withContext UpdateCheckResult.UpToDate(currentVersion)
                }

                val cleanVer = tagName.removePrefix("v").removePrefix("V")
                val assets = json.optJSONArray("assets")
                val assetList = buildList {
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val obj = assets.optJSONObject(i) ?: continue
                            add(
                                ReleaseAsset(
                                    name = obj.optString("name", "").trim(),
                                    downloadUrl = obj.optString("browser_download_url", "").trim(),
                                    sizeBytes = obj.optLong("size", -1L),
                                ),
                            )
                        }
                    }
                }

                val selectedAssets = selectReleaseAssets(assetList, cleanVer)
                    ?: return@withContext UpdateCheckResult.Error(
                        "Release $tagName incompleta (manca APK o file .sha256)",
                    )
                if (!isAllowedDownloadUrl(selectedAssets.apkUrl) || !isAllowedDownloadUrl(selectedAssets.checksumUrl)) {
                    return@withContext UpdateCheckResult.Error(
                        "URL asset di rilascio non valido o non attendibile",
                    )
                }

                val rawNotes = json.optString("body", "").trim()
                val truncatedNotes = if (rawNotes.length > MAX_NOTES_CHARS) {
                    rawNotes.take(MAX_NOTES_CHARS).trimEnd() + "…"
                } else {
                    rawNotes.ifBlank { "Miglioramenti generali e correzioni." }
                }

                UpdateCheckResult.UpdateAvailable(
                    ReleaseInfo(
                        versionName = cleanVer,
                        tagName = tagName,
                        releaseNotes = truncatedNotes,
                        apkDownloadUrl = selectedAssets.apkUrl,
                        checksumDownloadUrl = selectedAssets.checksumUrl,
                        expectedSizeBytes = selectedAssets.apkSizeBytes,
                        htmlUrl = json.optString("html_url", "https://github.com/$GITHUB_REPO/releases"),
                        apkFileName = selectedAssets.apkName,
                    ),
                )
            } finally {
                conn.disconnect()
            }
        }.getOrElse { err ->
            UpdateCheckResult.Error(err.message ?: "Errore di rete durante il controllo aggiornamenti")
        }
    }

    suspend fun downloadAndVerifyApk(
        release: ReleaseInfo,
        currentVersion: String,
        cacheDir: File,
        onProgress: (Float) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val updatesDir = File(cacheDir, "updates")
        val safeFileName = File(release.apkFileName.ifBlank { APK_ASSET_NAME }).name
            .takeIf { it.endsWith(".apk", ignoreCase = true) }
            ?: APK_ASSET_NAME
        val apkFile = File(updatesDir, safeFileName)

        runCatching {
            cleanupResidualUpdates(cacheDir)
            updatesDir.mkdirs()

            // 1. Download and validate .sha256 checksum first
            val shaConn = openValidatedConnection(
                initialUrl = release.checksumDownloadUrl,
                connectTimeoutMs = CHECK_TIMEOUT_MS,
                readTimeoutMs = 15_000,
                userAgent = "iris-mobile/$currentVersion",
            )
            val shaText = try {
                val code = shaConn.responseCode
                if (code !in 200..299) {
                    error("Impossibile scaricare file .sha256 (HTTP $code)")
                }
                shaConn.inputStream.use { readBoundedUtf8(it, MAX_SHA256_BYTES) }
            } finally {
                shaConn.disconnect()
            }

            val expectedSha = parseSha256File(shaText)
                ?: error("Formato checksum .sha256 non valido")

            // 2. Stream APK in 64 KB blocks
            val apkConn = openValidatedConnection(
                initialUrl = release.apkDownloadUrl,
                connectTimeoutMs = 10_000,
                readTimeoutMs = DOWNLOAD_TIMEOUT_MS,
                userAgent = "iris-mobile/$currentVersion",
            )

            try {
                val code = apkConn.responseCode
                if (code !in 200..299) {
                    error("Download APK fallito (HTTP $code)")
                }
                val contentLength = apkConn.contentLengthLong.takeIf { it > 0L }
                    ?: release.expectedSizeBytes.takeIf { it > 0L }
                    ?: -1L
                if (contentLength > MAX_APK_BYTES) {
                    error("APK di aggiornamento supera il limite massimo consentito")
                }

                val buf = ByteArray(STREAM_BUFFER_BYTES)
                var downloaded = 0L
                apkConn.inputStream.use { input ->
                    FileOutputStream(apkFile).use { output ->
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            downloaded += n
                            if (downloaded > MAX_APK_BYTES) {
                                error("Download APK interrotto: dimensione oltre il limite consentito")
                            }
                            output.write(buf, 0, n)
                            if (contentLength > 0L) {
                                onProgress((downloaded.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f))
                            } else {
                                onProgress(-1f)
                            }
                        }
                        output.flush()
                    }
                }
            } finally {
                apkConn.disconnect()
            }

            // 3. Mandatory SHA-256 verification; delete immediately on mismatch
            if (!verifyFileSha256(apkFile, expectedSha)) {
                apkFile.delete()
                error("Verifica SHA-256 fallita: l'APK scaricato è corrotto o alterato ed è stato eliminato.")
            }

            onProgress(1f)
            apkFile
        }.onFailure {
            runCatching { apkFile.delete() }
        }
    }
}
