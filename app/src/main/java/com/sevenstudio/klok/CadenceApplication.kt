package com.sevenstudio.klok

import android.app.Application
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import com.sevenstudio.klok.data.createProductionContainer
import com.sevenstudio.klok.engine.AlarmNotificationHelper
import com.sevenstudio.klok.system.WidgetRefreshReceiver

class CadenceApplication : Application() {

    @Volatile
    private var _container: AppContainer? = null

    var container: AppContainer
        get() = _container ?: synchronized(this) {
            _container ?: createProductionContainer(this).also { _container = it }
        }
        set(value) {
            synchronized(this) {
                _container = value
            }
        }

    override fun onCreate() {
        super.onCreate()
        runCatching { AlarmNotificationHelper.ensureNotificationChannel(this) }
        // Only initialize eagerly when user credential-encrypted storage is unlocked;
        // during Direct Boot (LOCKED_BOOT_COMPLETED), container stays lazy.
        if (isUserUnlockedSafe()) {
            container
            registerWallpaperColorsListener()
        } else {
            refreshWidgetsOnUnlock()
        }
    }

    /** The process is often up before the first unlock; then widgets need not wait for BOOT_COMPLETED. */
    private fun refreshWidgetsOnUnlock() {
        registerReceiver(
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    unregisterReceiver(this)
                    registerWallpaperColorsListener()
                    WidgetRefreshReceiver().onReceive(context, intent)
                }
            },
            IntentFilter(Intent.ACTION_USER_UNLOCKED),
            RECEIVER_NOT_EXPORTED,
        )
    }

    private fun registerWallpaperColorsListener() {
        runCatching {
            val wallpaperManager = WallpaperManager.getInstance(this)
            wallpaperManager.addOnColorsChangedListener(
                { _, which ->
                    if (which and WallpaperManager.FLAG_SYSTEM != 0 && isUserUnlockedSafe()) {
                        container.widgetAndTileUpdater.notifyStateChanged()
                    }
                },
                Handler(Looper.getMainLooper()),
            )
        }
    }

    private fun isUserUnlockedSafe(): Boolean =
        getSystemService(UserManager::class.java)?.isUserUnlocked != false
}
