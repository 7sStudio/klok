package com.sevenstudio.klok.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.sevenstudio.klok.BuildConfig
import com.sevenstudio.klok.contract.UpdateManager
import com.sevenstudio.klok.model.ReleaseInfo
import com.sevenstudio.klok.model.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlin.coroutines.coroutineContext

/**
 * Zero-runtime-dependency GitHub Releases auto-updater modeled on the `shhh-app` blueprint:
 * - JDK [HttpURLConnection] + Android [JSONObject] + [FileProvider]
 * - Strict HTTPS + GitHub host allowlist (plus optional injected local test endpoint)
 * - Streaming APK download to `cacheDir/updates/klok-update.apk` with distinct percentage
 *   progress updates, truncation guard, and guaranteed partial-file deletion on error/cancel
 */
class GitHubUpdateManager(
    context: Context,
    private val apiBaseUrl: String = DEFAULT_GITHUB_API_BASE,
) : UpdateManager {

    private val appContext = context.applicationContext
    private val injectedEndpointUri: URI? = if (apiBaseUrl != DEFAULT_GITHUB_API_BASE) {
        runCatching { URI(apiBaseUrl) }.getOrNull()
    } else {
        null
    }

    override suspend fun checkForUpdate(
        repoSlug: String,
        currentVersionName: String,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val cleanedRepo = repoSlug.trim().trim('/')
        if (cleanedRepo.isBlank() || !REPO_SLUG_REGEX.matches(cleanedRepo)) {
            return@withContext UpdateCheckResult.NotConfigured
        }

        val urlString = "${apiBaseUrl.trimEnd('/')}/repos/$cleanedRepo/releases/latest"
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", USER_AGENT)
            }

            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return@withContext UpdateCheckResult.Error("No published release or repo unavailable")
            }
            if (code == HttpURLConnection.HTTP_UNAUTHORIZED || code == HttpURLConnection.HTTP_FORBIDDEN) {
                return@withContext UpdateCheckResult.Error("GitHub access denied (HTTP $code)")
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckResult.Error("GitHub returned HTTP $code")
            }

            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val release = parseLatestRelease(body)
                ?: return@withContext UpdateCheckResult.Error("No installable APK found in latest release")

            if (!isAllowedDownloadUrl(release.apkUrl)) {
                return@withContext UpdateCheckResult.Error("Release download URL host is not allowed")
            }

            if (isNewer(remoteVersion = release.versionName, localVersion = currentVersionName)) {
                UpdateCheckResult.UpdateAvailable(release)
            } else {
                UpdateCheckResult.UpToDate
            }
        } catch (t: Throwable) {
            coroutineContext.ensureActive()
            UpdateCheckResult.Error(t.message ?: "Unable to check for updates")
        } finally {
            connection?.disconnect()
        }
    }

    override suspend fun downloadUpdate(
        release: ReleaseInfo,
        onProgress: (Int?) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        if (!isAllowedDownloadUrl(release.apkUrl)) {
            throw SecurityException("Disallowed update download URL: ${release.apkUrl}")
        }

        val destination = updateApkFile(appContext)
        if (destination.exists()) {
            destination.delete()
        }

        var completed = false
        var connection: HttpURLConnection? = null
        try {
            connection = openValidatedConnection(release.apkUrl)
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                throw IOException("Download failed with HTTP $responseCode")
            }

            val contentLength = connection.contentLengthLong
            val expectedTotal = when {
                contentLength > 0L -> contentLength
                release.apkSizeBytes > 0L -> release.apkSizeBytes
                else -> -1L
            }

            if (expectedTotal <= 0L) {
                onProgress(null)
            } else {
                onProgress(0)
            }

            var copied = 0L
            var lastReportedPercent = -1
            val buffer = ByteArray(BUFFER_SIZE_BYTES)

            connection.inputStream.use { input ->
                FileOutputStream(destination).use { output ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val bytesRead = input.read(buffer)
                        if (bytesRead == -1) break
                        output.write(buffer, 0, bytesRead)
                        copied += bytesRead

                        if (expectedTotal > 0L) {
                            val percent = ((copied * 100L) / expectedTotal).toInt().coerceIn(0, 100)
                            if (percent != lastReportedPercent) {
                                lastReportedPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (expectedTotal > 0L && copied < expectedTotal) {
                throw IOException("Download truncated ($copied of $expectedTotal bytes)")
            }
            if (copied <= 0L) {
                throw IOException("Downloaded APK is empty")
            }

            if (expectedTotal > 0L && lastReportedPercent < 100) {
                onProgress(100)
            }
            completed = true
            destination
        } finally {
            connection?.disconnect()
            if (!completed) {
                runCatching { destination.delete() }
            }
        }
    }

    override fun canInstall(): Boolean =
        runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

    override fun requestInstallPermissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.fromParts("package", appContext.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    override fun installUpdateIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apkFile,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    override fun launchInstall(apkFile: File): Boolean = runCatching {
        appContext.startActivity(installUpdateIntent(apkFile))
        true
    }.getOrDefault(false)

    override fun isCheckDue(lastCheckEpochMillis: Long, nowEpochMillis: Long): Boolean =
        lastCheckEpochMillis <= 0L || nowEpochMillis - lastCheckEpochMillis >= CHECK_THROTTLE_MS

    internal fun isAllowedDownloadUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        val host = uri.host?.lowercase() ?: return false

        val injected = injectedEndpointUri
        if (injected != null &&
            scheme == injected.scheme?.lowercase() &&
            host == injected.host?.lowercase()
        ) {
            return true
        }

        return scheme == "https" && host in ALLOWED_GITHUB_HOSTS
    }

    /**
     * Follows up to 5 HTTP redirects manually so every redirect target is verified against
     * [isAllowedDownloadUrl] before streaming bytes.
     */
    private fun openValidatedConnection(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS + 1) {
            if (!isAllowedDownloadUrl(currentUrl)) {
                throw SecurityException("Redirect to disallowed host: $currentUrl")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Redirect response missing Location header")
                }
                currentUrl = URI(currentUrl).resolve(location).toString()
            } else {
                return conn
            }
        }
        throw IOException("Too many redirects while downloading update")
    }

    companion object {
        const val DEFAULT_GITHUB_REPO = "7sStudio/klok"
        private const val DEFAULT_GITHUB_API_BASE = "https://api.github.com"
        private const val USER_AGENT = "klok-updater"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val TIMEOUT_MS = 10_000
        private const val BUFFER_SIZE_BYTES = 8 * 1024
        private const val MAX_REDIRECTS = 5
        private const val CHECK_THROTTLE_MS = 60L * 60L * 1000L

        private val REPO_SLUG_REGEX = Regex("""^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$""")

        fun resolveDefaultRepo(buildConfigRepo: String = BuildConfig.GITHUB_REPO): String =
            buildConfigRepo.trim().ifBlank { DEFAULT_GITHUB_REPO }

        fun resolveEffectiveRepo(
            overrideRepo: String,
            buildConfigRepo: String = BuildConfig.GITHUB_REPO,
        ): String = overrideRepo.trim().ifBlank { resolveDefaultRepo(buildConfigRepo) }

        val ALLOWED_GITHUB_HOSTS: Set<String> = setOf(
            "github.com",
            "api.github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
        )

        fun updateApkFile(context: Context): File =
            File(context.applicationContext.cacheDir, "updates/klok-update.apk").apply {
                parentFile?.mkdirs()
            }

        /**
         * Parses GitHub Releases `/releases/latest` JSON response and extracts the first `.apk` asset.
         */
        fun parseLatestRelease(rawJson: String): ReleaseInfo? = runCatching {
            val obj = JSONObject(rawJson)
            val rawTag = obj.optString("tag_name", "").trim()
            if (rawTag.isBlank()) return null
            val versionName = rawTag.removePrefix("v").removePrefix("V").trim()
            if (versionName.isBlank()) return null

            val notes = if (obj.isNull("body")) "" else obj.optString("body", "").trim()
            val assets = obj.optJSONArray("assets") ?: return null

            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    val downloadUrl = asset.optString("browser_download_url", "").trim()
                    if (downloadUrl.isBlank()) continue
                    val size = asset.optLong("size", 0L).coerceAtLeast(0L)
                    return ReleaseInfo(
                        versionName = versionName,
                        notes = notes,
                        apkUrl = downloadUrl,
                        apkSizeBytes = size,
                    )
                }
            }
            null
        }.getOrNull()

        /**
         * Compares dotted numeric versions (`1.10.0 > 1.9.9`, `1.3 > 1.2.9`, strips leading `v`/`V`
         * and trailing pre-release suffixes like `-beta`).
         */
        fun isNewer(remoteVersion: String, localVersion: String): Boolean {
            val remoteParts = parseVersionParts(remoteVersion)
            val localParts = parseVersionParts(localVersion)
            val maxLen = maxOf(remoteParts.size, localParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val l = localParts.getOrElse(i) { 0 }
                if (r != l) return r > l
            }
            return false
        }

        private fun parseVersionParts(version: String): List<Int> =
            version.trim()
                .removePrefix("v")
                .removePrefix("V")
                .split('.')
                .map { segment ->
                    segment.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
                }
    }
}
