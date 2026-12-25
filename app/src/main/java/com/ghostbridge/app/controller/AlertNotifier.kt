package com.ghostbridge.app.controller

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.ghostbridge.app.MainActivity
import com.ghostbridge.app.R
import com.ghostbridge.app.data.model.AlertEventPayload
import com.ghostbridge.app.ui.permissions.PermissionHelper
import java.util.concurrent.atomic.AtomicInteger

class AlertNotifier(private val context: Context) {

    private val nextNotifId = AtomicInteger(3000)

    init {
        createChannels()
    }

    fun showAlert(event: AlertEventPayload) {
        if (!PermissionHelper.hasPostNotificationsPermission(context)) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val notifId = nextNotifId.getAndIncrement()

        val hasOtp = !event.otpCode.isNullOrBlank()
        val channelId = if (hasOtp) OTP_CHANNEL_ID else NORMAL_CHANNEL_ID
        val title = if (hasOtp) {
            "OTP ${event.otpCode} • ${event.appName}"
        } else {
            "${event.appName}: ${event.title}"
        }
        val body = event.body.ifBlank { event.title }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(if (hasOtp) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openPi)

        if (hasOtp) {
            val copyIntent = Intent(context, OtpActionReceiver::class.java).apply {
                putExtra(OtpActionReceiver.EXTRA_OTP, event.otpCode)
                putExtra(OtpActionReceiver.EXTRA_NOTIF_ID, notifId)
            }
            val copyPi = PendingIntent.getBroadcast(
                context,
                notifId,
                copyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                android.R.drawable.ic_menu_save,
                "Copy OTP ${event.otpCode}",
                copyPi
            )
        }

        nm.notify(notifId, builder.build())
    }

    private fun createChannels() {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val otpChannel = NotificationChannel(
            OTP_CHANNEL_ID,
            context.getString(R.string.mirrored_alert_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.mirrored_alert_channel_desc)
            enableVibration(true)
        }
        val normalChannel = NotificationChannel(
            NORMAL_CHANNEL_ID,
            "Mirrored App Notifications",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Regular notifications mirrored from Host phone."
        }
        nm.createNotificationChannel(otpChannel)
        nm.createNotificationChannel(normalChannel)
    }

    companion object {
        private const val OTP_CHANNEL_ID = "ghostbridge_otp_alerts"
        private const val NORMAL_CHANNEL_ID = "ghostbridge_mirrored_notifs"
    }
}
