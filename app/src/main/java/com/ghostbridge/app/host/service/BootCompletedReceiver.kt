package com.ghostbridge.app.host.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ghostbridge.app.data.model.DeviceRole
import com.ghostbridge.app.data.prefs.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != "android.intent.action.QUICKBOOT_POWERON") {
            return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val role = AppPreferences(context.applicationContext).settings.first().role
                if (role == DeviceRole.HOST) {
                    HostForegroundService.start(context.applicationContext)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
