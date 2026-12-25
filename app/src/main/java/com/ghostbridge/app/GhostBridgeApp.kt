package com.ghostbridge.app

import android.app.Application
import com.ghostbridge.app.controller.ControllerManager
import com.ghostbridge.app.data.prefs.AppPreferences
import com.ghostbridge.app.host.shizuku.ShizukuManager

class GhostBridgeApp : Application() {

    lateinit var preferences: AppPreferences
        private set

    lateinit var shizukuManager: ShizukuManager
        private set

    lateinit var controllerManager: ControllerManager
        private set

    override fun onCreate() {
        super.onCreate()
        preferences = AppPreferences(applicationContext)
        shizukuManager = ShizukuManager()
        controllerManager = ControllerManager(applicationContext, preferences)
    }
}
