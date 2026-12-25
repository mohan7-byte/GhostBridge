package com.ghostbridge.app

import android.app.Application
import com.ghostbridge.app.controller.ControllerManager
import com.ghostbridge.app.data.prefs.AppPreferences
import com.ghostbridge.app.host.shizuku.ShizukuManager
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date

class GhostBridgeApp : Application() {

    lateinit var preferences: AppPreferences
        private set

    lateinit var shizukuManager: ShizukuManager
        private set

    lateinit var controllerManager: ControllerManager
        private set

    override fun onCreate() {
        super.onCreate()
        installCrashRecorder()
        preferences = AppPreferences(applicationContext)
        shizukuManager = ShizukuManager()
        controllerManager = ControllerManager(applicationContext, preferences)
    }

    fun readLastCrash(): String? {
        val f = File(filesDir, CRASH_FILE)
        return runCatching {
            if (f.exists()) f.readText().takeIf { it.isNotBlank() } else null
        }.getOrNull()
    }

    fun clearLastCrash() {
        runCatching { File(filesDir, CRASH_FILE).delete() }
    }

    private fun installCrashRecorder() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val report = "Time: ${Date()}\nThread: ${thread.name}\n\n${sw.toString().take(4000)}"
                File(filesDir, CRASH_FILE).writeText(report)
            }
            prev?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        private const val CRASH_FILE = "last_crash.txt"
    }
}
