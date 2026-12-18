package com.sevenstudio.klok.model

/**
 * Metadata for a GitHub Release containing an installable APK asset.
 */
data class ReleaseInfo(
    val versionName: String,
    val notes: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
)

/**
 * Outcome of querying GitHub Releases API for a newer Klok version.
 */
sealed interface UpdateCheckResult {
    data object UpToDate : UpdateCheckResult
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult
    data object NotConfigured : UpdateCheckResult
    data class Error(val message: String = "") : UpdateCheckResult
}

/**
 * UI state machine for the GitHub auto-updater flow.
 */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data object NotConfigured : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    data class NeedsInstallPermission(val release: ReleaseInfo) : UpdateState
    data class Downloading(val release: ReleaseInfo, val progressPercent: Int?) : UpdateState
    data class ReadyToInstall(val release: ReleaseInfo, val apkPath: String) : UpdateState
    data class Failed(val release: ReleaseInfo?, val message: String) : UpdateState
}
