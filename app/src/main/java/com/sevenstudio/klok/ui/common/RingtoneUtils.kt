package com.sevenstudio.klok.ui.common

import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.sevenstudio.klok.engine.AlarmAudioPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object RingtoneUtils {
    const val SILENT_URI: String = AlarmAudioPlayer.SILENT_SOUND_URI

    fun isSilent(soundUri: String?): Boolean = AlarmAudioPlayer.isSilentSoundUri(soundUri)

    fun buildAlarmRingtonePickerIntent(currentUri: String?, title: String = "Alarm sound"): Intent {
        val existingUri: Uri? = when {
            currentUri == null -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            isSilent(currentUri) -> null
            else -> runCatching { Uri.parse(currentUri) }.getOrNull()
        }
        return Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, title)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
            putExtra(
                RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            )
        }
    }

    /**
     * Parses the result from [RingtoneManager.ACTION_RINGTONE_PICKER].
     * Returns "silent" for explicit Silent, null for default system alarm, or the selected URI string.
     */
    fun parseRingtonePickerResult(data: Intent?): String? {
        val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        }
        if (pickedUri == null) return SILENT_URI
        val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        return if (defaultUri != null && pickedUri == defaultUri) null else pickedUri.toString()
    }

    fun resolveSoundDisplayName(context: Context, soundUri: String?, inheritedName: String? = null): String {
        if (soundUri == null) {
            if (inheritedName != null) return inheritedName
            return runCatching {
                val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                val title = defaultUri?.let { RingtoneManager.getRingtone(context, it)?.getTitle(context) }
                when {
                    title.isNullOrBlank() -> "Default"
                    title.startsWith("Default", ignoreCase = true) -> title
                    else -> "Default ($title)"
                }
            }.getOrDefault("Default")
        }
        if (isSilent(soundUri)) return "Silent"
        return runCatching {
            val uri = Uri.parse(soundUri)
            RingtoneManager.getRingtone(context, uri)?.getTitle(context)
                ?.takeIf { it.isNotBlank() }
                ?: "Custom"
        }.getOrDefault("Custom")
    }
}

/**
 * Resolves alarm ringtone title asynchronously on [Dispatchers.IO] to avoid main-thread IPC during composition.
 */
@Composable
fun rememberSoundDisplayName(
    soundUri: String?,
    prefix: String? = null,
): String {
    val context = LocalContext.current
    val fallback = when {
        soundUri == null -> "Default"
        RingtoneUtils.isSilent(soundUri) -> "Silent"
        else -> "Custom"
    }
    val resolved by produceState(
        initialValue = fallback,
        key1 = soundUri,
        key2 = context,
    ) {
        value = withContext(Dispatchers.IO) {
            RingtoneUtils.resolveSoundDisplayName(context, soundUri)
        }
    }
    return if (prefix != null) "$prefix \u00B7 $resolved" else resolved
}
