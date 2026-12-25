package com.ghostbridge.app.controller

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.ghostbridge.app.MainActivity
import com.ghostbridge.app.R
import com.ghostbridge.app.ui.permissions.PermissionHelper

class BatteryAlertNotifier(private val context: Context) {

    private var lowAlertSent = false
    private var highAlertSent = false

    init {
        createChannel()
    }

    fun evaluate(
        batteryPercent: Int,
        isCharging: Boolean,
        lowThreshold: Int,
        highThreshold: Int
    ) {
        if (batteryPercent !in 0..100) return

        // Low battery alert (with 5% hysteresis reset)
        if (!isCharging && batteryPercent <= lowThreshold) {
            if (!lowAlertSent) {
                lowAlertSent = true
                postAlert(
                    id = LOW_NOTIF_ID,
                    title = "Redmi Battery Low ($batteryPercent%)",
                    text = "Plug in your Host phone now so it doesn't power off and lose Shizuku."
                )
            }
        } else if (isCharging || batteryPercent >= lowThreshold + 5) {
            lowAlertSent = false
        }

        // High battery alert while charging (with 5% hysteresis reset)
        if (isCharging && batteryPercent >= highThreshold) {
            if (!highAlertSent) {
                highAlertSent = true
                postAlert(
                    id = HIGH_NOTIF_ID,
                    title = "Redmi Battery at $batteryPercent%",
                    text = "Safe to unplug the Host phone to protect battery health."
                )
            }
        } else if (!isCharging || batteryPercent <= highThreshold - 5) {
            highAlertSent = false
        }
    }

    private fun postAlert(id: Int, title: String, text: String) {
        if (!PermissionHelper.hasPostNotificationsPermission(context)) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            id,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(id, notification)
    }

    private fun createChannel() {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.battery_alert_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.battery_alert_channel_desc)
            enableVibration(true)
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "ghostbridge_battery_alerts"
        private const val LOW_NOTIF_ID = 2001
        private const val HIGH_NOTIF_ID = 2002
    }
}
