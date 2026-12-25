package com.ghostbridge.app.host.media

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.AlertEventPayload
import com.ghostbridge.app.data.model.AlertSourceType
import com.ghostbridge.app.host.alerts.HostAlertBus
import com.ghostbridge.app.host.alerts.OtpExtractor
import java.util.UUID

class GhostBridgeNotificationListener : NotificationListenerService() {

    private val ignoredPackages = setOf(
        "android",
        "com.android.systemui",
        "com.ghostbridge.app",
        "com.miui.securitycenter",
        "com.miui.powerkeeper"
    )

    override fun onListenerConnected() {
        super.onListenerConnected()
        DiagnosticLog.info("NotifListener", "Connected; observing media & notifications")
        MediaSessionRepository.start(applicationContext)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        DiagnosticLog.info("NotifListener", "Disconnected")
        MediaSessionRepository.stop()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg in ignoredPackages || pkg == packageName) return

        val notif = sbn.notification ?: return
        val flags = notif.flags
        // Ignore ongoing background services & silent group headers
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notif.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val body = if (bigText.isNotEmpty()) bigText else normalText
        if (title.isEmpty() && body.isEmpty()) return

        val appName = runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg)

        val otp = OtpExtractor.extract("$title $body")
        HostAlertBus.emit(
            AlertEventPayload(
                id = UUID.randomUUID().toString(),
                sourceType = AlertSourceType.NOTIFICATION,
                appName = appName,
                packageName = pkg,
                sender = appName,
                title = title.ifEmpty { appName },
                body = body,
                otpCode = otp,
                timestampMs = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
            )
        )
    }
}
