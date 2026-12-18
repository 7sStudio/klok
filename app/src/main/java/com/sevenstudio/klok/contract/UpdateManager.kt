package com.sevenstudio.klok.contract

import android.content.Intent
import com.sevenstudio.klok.model.ReleaseInfo
import com.sevenstudio.klok.model.UpdateCheckResult
import java.io.File

/**
 * Zero-runtime-dependency GitHub Releases auto-updater (JDK HttpURLConnection + JSONObject + FileProvider).
 */
interface UpdateManager {
    /**
     * Queries GitHub Releases API (`GET /repos/<owner>/<repo>/releases/latest`) and compares
     * against [currentVersionName]. Returns [UpdateCheckResult.NotConfigured] if [repoSlug] is blank.
     */
    suspend fun checkForUpdate(
        repoSlug: String,
        currentVersionName: String,
    ): UpdateCheckResult

    /**
     * Streams the release APK to `cacheDir/updates/klok-update.apk`, enforcing HTTPS + GitHub host
     * allowlist and deleting partial files on I/O error or coroutine cancellation.
     * Invokes [onProgress] with distinct percentages (0..100) or null if total size is unknown.
     */
    suspend fun downloadUpdate(
        release: ReleaseInfo,
        onProgress: (Int?) -> Unit,
    ): File

    fun canInstall(): Boolean
    fun requestInstallPermissionIntent(): Intent
    fun installUpdateIntent(apkFile: File): Intent
    fun launchInstall(apkFile: File): Boolean

    /** True when [lastCheckEpochMillis] is 0 or at least 1 hour has elapsed since the last check. */
    fun isCheckDue(lastCheckEpochMillis: Long, nowEpochMillis: Long): Boolean
}
