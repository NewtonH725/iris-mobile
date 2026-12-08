package io.github.newtonh725.irismobile.updater

import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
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

    private val SHA256_HEX_RE = Regex("^[0-9a-fA-F]{64}$")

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
            val url = URL("https://api.github.com/repos/$GITHUB_REPO/releases/latest")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CHECK_TIMEOUT_MS
                readTimeout = CHECK_TIMEOUT_MS
                setRequestProperty("User-Agent", "iris-mobile/$currentVersion")
                setRequestProperty("Accept", "application/vnd.github+json")
            }

            try {
                val code = conn.responseCode
                if (code == 404) {
                    return@withContext UpdateCheckResult.UpToDate(currentVersion)
                }
                if (code !in 200..299) {
                    return@withContext UpdateCheckResult.Error("GitHub API ha risposto HTTP $code")
                }

                val jsonText = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(jsonText)
                val tagName = json.optString("tag_name", "").trim()
                if (tagName.isEmpty() || !isRemoteNewer(currentVersion, tagName)) {
                    return@withContext UpdateCheckResult.UpToDate(currentVersion)
                }

                val assets = json.optJSONArray("assets")
                var apkUrl: String? = null
                var apkSize = -1L
                var shaUrl: String? = null

                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val obj = assets.optJSONObject(i) ?: continue
                        val name = obj.optString("name", "")
                        val dlUrl = obj.optString("browser_download_url", "")
                        if (name == APK_ASSET_NAME && dlUrl.isNotBlank()) {
                            apkUrl = dlUrl
                            apkSize = obj.optLong("size", -1L)
                        } else if (name == CHECKSUM_ASSET_NAME && dlUrl.isNotBlank()) {
                            shaUrl = dlUrl
                        }
                    }
                }

                if (apkUrl.isNullOrBlank() || shaUrl.isNullOrBlank()) {
                    return@withContext UpdateCheckResult.Error(
                        "Release $tagName incompleta (manca APK o file .sha256)",
                    )
                }

                val rawNotes = json.optString("body", "").trim()
                val truncatedNotes = if (rawNotes.length > MAX_NOTES_CHARS) {
                    rawNotes.take(MAX_NOTES_CHARS).trimEnd() + "…"
                } else {
                    rawNotes.ifBlank { "Miglioramenti generali e correzioni." }
                }

                val cleanVer = tagName.removePrefix("v").removePrefix("V")
                UpdateCheckResult.UpdateAvailable(
                    ReleaseInfo(
                        versionName = cleanVer,
                        tagName = tagName,
                        releaseNotes = truncatedNotes,
                        apkDownloadUrl = apkUrl,
                        checksumDownloadUrl = shaUrl,
                        expectedSizeBytes = apkSize,
                        htmlUrl = json.optString("html_url", "https://github.com/$GITHUB_REPO/releases"),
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
        val apkFile = File(updatesDir, APK_ASSET_NAME)

        runCatching {
            cleanupResidualUpdates(cacheDir)
            updatesDir.mkdirs()

            // 1. Download and validate .sha256 checksum first
            val shaConn = (URL(release.checksumDownloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CHECK_TIMEOUT_MS
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "iris-mobile/$currentVersion")
            }
            val shaText = try {
                val code = shaConn.responseCode
                if (code !in 200..299) {
                    error("Impossibile scaricare file .sha256 (HTTP $code)")
                }
                shaConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                shaConn.disconnect()
            }

            val expectedSha = parseSha256File(shaText)
                ?: error("Formato checksum .sha256 non valido")

            // 2. Stream APK in 64 KB blocks
            val apkConn = (URL(release.apkDownloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = DOWNLOAD_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "iris-mobile/$currentVersion")
            }

            try {
                val code = apkConn.responseCode
                if (code !in 200..299) {
                    error("Download APK fallito (HTTP $code)")
                }
                val contentLength = apkConn.contentLengthLong.takeIf { it > 0L }
                    ?: release.expectedSizeBytes.takeIf { it > 0L }
                    ?: -1L

                val buf = ByteArray(STREAM_BUFFER_BYTES)
                var downloaded = 0L
                apkConn.inputStream.use { input ->
                    FileOutputStream(apkFile).use { output ->
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            downloaded += n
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
