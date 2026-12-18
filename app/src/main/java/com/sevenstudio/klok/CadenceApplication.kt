package com.sevenstudio.klok

import android.app.Application
import android.os.UserManager
import com.sevenstudio.klok.data.createProductionContainer
import com.sevenstudio.klok.engine.AlarmNotificationHelper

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
        val userManager = getSystemService(UserManager::class.java)
        if (userManager?.isUserUnlocked != false) {
            container
        }
    }
}
