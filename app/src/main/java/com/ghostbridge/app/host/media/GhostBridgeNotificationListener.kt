package com.ghostbridge.app.host.media

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.ghostbridge.app.data.log.DiagnosticLog

class GhostBridgeNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        DiagnosticLog.info("NotifListener", "Connected; observing media sessions")
        MediaSessionRepository.start(applicationContext)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        DiagnosticLog.info("NotifListener", "Disconnected")
        MediaSessionRepository.stop()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        // Milestone 2 will extract SMS/App notifications & OTP codes here
    }
}
