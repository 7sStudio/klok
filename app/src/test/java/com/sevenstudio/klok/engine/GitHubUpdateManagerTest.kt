package com.sevenstudio.klok.engine

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.sevenstudio.klok.model.AppSettings
import com.sevenstudio.klok.model.ReleaseInfo
import com.sevenstudio.klok.model.UpdateCheckResult
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class GitHubUpdateManagerTest {

    private lateinit var context: Context
    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private lateinit var manager: GitHubUpdateManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
        manager = GitHubUpdateManager(context = context, apiBaseUrl = baseUrl)
    }

    @After
    fun tearDown() {
        server.stop(0)
        GitHubUpdateManager.updateApkFile(context).delete()
    }

    @Test
    fun isNewer_handlesSemanticVersioningAndPrefixes() {
        assertTrue(GitHubUpdateManager.isNewer("v1.10.0", "1.9.9"))
        assertTrue(GitHubUpdateManager.isNewer("1.3", "1.2.9"))
        assertTrue(GitHubUpdateManager.isNewer("V2.0.0-beta1", "1.9.9"))
        assertFalse(GitHubUpdateManager.isNewer("1.0.0", "1.0.0"))
        assertFalse(GitHubUpdateManager.isNewer("v1.0.0-rc1", "1.0.0"))
        assertFalse(GitHubUpdateManager.isNewer("0.9.9", "1.0.0"))
    }

    @Test
    fun parseLatestRelease_extractsFirstApkAssetAndHandlesNullBody() {
        val json = """
            {
              "tag_name": "v1.2.0",
              "body": null,
              "assets": [
                {"name": "checksums.txt", "browser_download_url": "https://github.com/o/r/releases/download/v1.2.0/checksums.txt", "size": 120},
                {"name": "klok-1.2.0.apk", "browser_download_url": "https://github.com/o/r/releases/download/v1.2.0/klok-1.2.0.apk", "size": 4096}
              ]
            }
        """.trimIndent()

        val release = GitHubUpdateManager.parseLatestRelease(json)
        assertNotNull(release)
        assertEquals("1.2.0", release!!.versionName)
        assertEquals("", release.notes)
        assertEquals("https://github.com/o/r/releases/download/v1.2.0/klok-1.2.0.apk", release.apkUrl)
        assertEquals(4096L, release.apkSizeBytes)

        assertNull(GitHubUpdateManager.parseLatestRelease("""{"tag_name":"v1.2.0","assets":[]}"""))
        assertNull(GitHubUpdateManager.parseLatestRelease("not json"))
    }

    @Test
    fun isAllowedDownloadUrl_enforcesHttpsAndGitHubHostAllowlist() {
        val prodManager = GitHubUpdateManager(context)
        assertTrue(prodManager.isAllowedDownloadUrl("https://github.com/7sStudio/klok/releases/download/v1.1.0/klok.apk"))
        assertTrue(prodManager.isAllowedDownloadUrl("https://objects.githubusercontent.com/some/asset.apk"))
        assertTrue(prodManager.isAllowedDownloadUrl("https://release-assets.githubusercontent.com/some/asset.apk"))
        assertFalse(prodManager.isAllowedDownloadUrl("http://github.com/7sStudio/klok/releases/download/v1.1.0/klok.apk"))
        assertFalse(prodManager.isAllowedDownloadUrl("https://evil.example.com/klok.apk"))
    }

    @Test
    fun checkForUpdate_endToEndAgainstLocalHttpServer() = runTest {
        val apkUrl = "$baseUrl/download/klok-1.2.0.apk"
        val json = """
            {
              "tag_name": "v1.2.0",
              "body": "Added progressive volume and swipe gestures.",
              "assets": [
                {"name": "klok-1.2.0.apk", "browser_download_url": "$apkUrl", "size": 2048}
              ]
            }
        """.trimIndent().toByteArray()

        server.createContext("/repos/7sStudio/klok/releases/latest") { exchange ->
            exchange.sendResponseHeaders(200, json.size.toLong())
            exchange.responseBody.use { it.write(json) }
        }

        // Blank repo returns NotConfigured
        assertEquals(UpdateCheckResult.NotConfigured, manager.checkForUpdate("", "1.0.0"))

        // Newer release returns UpdateAvailable
        val available = manager.checkForUpdate("7sStudio/klok", "1.0.0")
        assertTrue(available is UpdateCheckResult.UpdateAvailable)
        val release = (available as UpdateCheckResult.UpdateAvailable).release
        assertEquals("1.2.0", release.versionName)
        assertEquals("Added progressive volume and swipe gestures.", release.notes)

        // Same version returns UpToDate
        assertEquals(UpdateCheckResult.UpToDate, manager.checkForUpdate("7sStudio/klok", "1.2.0"))
    }

    @Test
    fun downloadUpdate_streamsWithProgressAndDeletesPartialOnTruncation() = runTest {
        val payloadBytes = ByteArray(24 * 1024) { (it % 251).toByte() }
        server.createContext("/download/klok.apk") { exchange ->
            exchange.sendResponseHeaders(200, payloadBytes.size.toLong())
            exchange.responseBody.use { it.write(payloadBytes) }
        }

        val release = ReleaseInfo(
            versionName = "1.2.0",
            notes = "Test",
            apkUrl = "$baseUrl/download/klok.apk",
            apkSizeBytes = payloadBytes.size.toLong(),
        )
        val progress = mutableListOf<Int?>()
        val file = manager.downloadUpdate(release) { pct -> progress.add(pct) }

        assertTrue(file.exists())
        assertArrayEquals(payloadBytes, file.readBytes())
        assertEquals(100, progress.last())

        // Truncated download must throw IOException and delete partial file
        server.createContext("/download/truncated.apk") { exchange ->
            exchange.sendResponseHeaders(200, 10_000L)
            exchange.responseBody.use { it.write(ByteArray(500)) }
        }
        val truncatedRelease = release.copy(
            apkUrl = "$baseUrl/download/truncated.apk",
            apkSizeBytes = 10_000L,
        )
        var threw = false
        try {
            manager.downloadUpdate(truncatedRelease) {}
        } catch (_: IOException) {
            threw = true
        }
        assertTrue("Expected IOException on truncated download", threw)
        assertFalse("Partial APK must be deleted on error", GitHubUpdateManager.updateApkFile(context).exists())
    }

    @Test
    fun isCheckDue_enforcesHourlyThrottle() {
        val hourMs = 60L * 60L * 1000L
        assertTrue(manager.isCheckDue(0L, 1_000_000L))
        assertFalse(manager.isCheckDue(1_000_000L, 1_000_000L + hourMs - 1L))
        assertTrue(manager.isCheckDue(1_000_000L, 1_000_000L + hourMs))
    }

    @Test
    fun defaultRepoResolution_uses7sStudioKlokAndAutoCheckEnabledByDefault() {
        assertEquals("7sStudio/klok", GitHubUpdateManager.DEFAULT_GITHUB_REPO)
        assertEquals("7sStudio/klok", GitHubUpdateManager.resolveDefaultRepo(""))
        assertEquals("7sStudio/klok", GitHubUpdateManager.resolveDefaultRepo("   "))
        assertEquals("7sStudio/klok", GitHubUpdateManager.resolveEffectiveRepo("", ""))
        assertEquals("custom/klok", GitHubUpdateManager.resolveEffectiveRepo("custom/klok", "7sStudio/klok"))
        assertTrue(AppSettings().autoUpdateCheckEnabled)
    }

    @Test
    fun parseLatestRelease_parsesKlokVersionedApkAssetAndHandles404Gracefully() = runTest {
        val json = """
            {
              "tag_name": "v1.0.0",
              "body": "Initial Klok release.",
              "assets": [
                {
                  "name": "Klok-v1.0.0.apk",
                  "browser_download_url": "https://github.com/7sStudio/klok/releases/download/v1.0.0/Klok-v1.0.0.apk",
                  "size": 18432000
                }
              ]
            }
        """.trimIndent()

        val release = GitHubUpdateManager.parseLatestRelease(json)
        assertNotNull(release)
        assertEquals("1.0.0", release!!.versionName)
        assertEquals(
            "https://github.com/7sStudio/klok/releases/download/v1.0.0/Klok-v1.0.0.apk",
            release.apkUrl,
        )
        assertEquals(18_432_000L, release.apkSizeBytes)

        server.createContext("/repos/7sStudio/klok/releases/latest") { exchange ->
            val err = """{"message":"Not Found"}""".toByteArray()
            exchange.sendResponseHeaders(404, err.size.toLong())
            exchange.responseBody.use { it.write(err) }
        }
        val missing = manager.checkForUpdate("7sStudio/klok", "1.0.0")
        assertTrue(missing is UpdateCheckResult.Error)
        assertTrue((missing as UpdateCheckResult.Error).message.contains("No published release"))
    }
}
