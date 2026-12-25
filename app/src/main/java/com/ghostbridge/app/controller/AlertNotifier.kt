package com.ghostbridge.app.controller

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.ghostbridge.app.MainActivity
import com.ghostbridge.app.R
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.AlertEventPayload
import com.ghostbridge.app.ui.permissions.PermissionHelper
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Mirrors Redmi notifications 1:1 on Samsung with cached original app icons, BigText content,
 * Copy OTP button, original Action buttons (including Direct Reply RemoteInput!), and
 * 2-way Dismiss synchronization.
 */
class AlertNotifier(private val context: Context) {

    private val tag = "AlertNotif"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val nm = context.getSystemService(NotificationManager::class.java)
    private val nextNotifId = AtomicInteger(3000)
    private val keyToNotifId = ConcurrentHashMap<String, Int>()
    private val iconCache = ConcurrentHashMap<String, Bitmap>()

    init {
        runCatching { createChannels() }
    }

    fun showAlert(event: AlertEventPayload) {
        if (!event.iconBase64.isNullOrBlank() && event.packageName.isNotBlank()) {
            runCatching {
                val bytes = Base64.decode(event.iconBase64, Base64.NO_WRAP)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let {
                    iconCache[event.packageName] = it
                }
            }
        }

        mainHandler.post {
            runCatching {
                if (!PermissionHelper.hasPostNotificationsPermission(context)) return@runCatching
                val manager = nm ?: return@runCatching

                val notifId = if (event.notifKey.isNotBlank()) {
                    keyToNotifId.getOrPut(event.notifKey) { nextNotifId.getAndIncrement() }
                } else {
                    nextNotifId.getAndIncrement()
                }

                val hasOtp = !event.otpCode.isNullOrBlank()
                val channelId = if (hasOtp) OTP_CHANNEL_ID else NORMAL_CHANNEL_ID
                val title = if (hasOtp) {
                    "OTP ${event.otpCode} • ${event.title.ifBlank { event.appName }}"
                } else {
                    event.title.ifBlank { event.appName }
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

                val cachedIcon = iconCache[event.packageName]?.takeIf { !it.isRecycled }

                val builder = NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(android.R.drawable.stat_notify_chat)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setSubText(listOf(event.appName, event.subText).filter { it.isNotBlank() }.joinToString(" • "))
                    .setLargeIcon(cachedIcon)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setPriority(if (hasOtp) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
                    .setWhen(event.timestampMs.takeIf { it > 0L } ?: System.currentTimeMillis())
                    .setShowWhen(true)
                    .setAutoCancel(true)
                    .setContentIntent(openPi)

                // 2-way Dismiss sync: swiping on Samsung removes it on Redmi too
                if (event.notifKey.isNotBlank()) {
                    val dismissIntent = Intent(context, MirroredNotifActionReceiver::class.java).apply {
                        action = MirroredNotifActionReceiver.ACTION_DISMISS
                        putExtra(MirroredNotifActionReceiver.EXTRA_NOTIF_KEY, event.notifKey)
                    }
                    val dismissPi = PendingIntent.getBroadcast(
                        context,
                        notifId + 100_000,
                        dismissIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    builder.setDeleteIntent(dismissPi)
                }

                // One-Tap Copy OTP button
                if (hasOtp) {
                    val copyIntent = Intent(context, OtpActionReceiver::class.java).apply {
                        putExtra(OtpActionReceiver.EXTRA_OTP, event.otpCode)
                        putExtra(OtpActionReceiver.EXTRA_NOTIF_ID, notifId)
                    }
                    val copyPi = PendingIntent.getBroadcast(
                        context,
                        notifId + 200_000,
                        copyIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    builder.addAction(android.R.drawable.ic_menu_save, "Copy OTP ${event.otpCode}", copyPi)
                }

                // Mirror original notification action buttons (including Direct Reply RemoteInput!)
                if (event.notifKey.isNotBlank()) {
                    val remainingSlots = (3 - if (hasOtp) 1 else 0).coerceAtLeast(0)
                    event.actions.take(remainingSlots).forEach { act ->
                        val actIntent = Intent(context, MirroredNotifActionReceiver::class.java).apply {
                            action = MirroredNotifActionReceiver.ACTION_TRIGGER
                            putExtra(MirroredNotifActionReceiver.EXTRA_NOTIF_KEY, event.notifKey)
                            putExtra(MirroredNotifActionReceiver.EXTRA_ACTION_INDEX, act.index)
                        }
                        // RemoteInput PendingIntents MUST be mutable (and NOT FLAG_IMMUTABLE on API 29 either!)
                        val flags = if (act.hasRemoteInput) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                            } else {
                                PendingIntent.FLAG_UPDATE_CURRENT
                            }
                        } else {
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        }
                        val actPi = PendingIntent.getBroadcast(
                            context,
                            notifId + 300_000 + act.index,
                            actIntent,
                            flags
                        )
                        val actionBuilder = NotificationCompat.Action.Builder(0, act.title, actPi)
                        if (act.hasRemoteInput) {
                            val ri = RemoteInput.Builder(MirroredNotifActionReceiver.KEY_REPLY_TEXT)
                                .setLabel(act.title)
                                .build()
                            actionBuilder.addRemoteInput(ri)
                        }
                        builder.addAction(actionBuilder.build())
                    }
                }

                manager.notify(notifId, builder.build())
            }.onFailure {
                DiagnosticLog.error(tag, "Mirrored notification failed", it)
            }
        }
    }

    fun cancelByRemoteKey(notifKey: String) {
        val id = keyToNotifId.remove(notifKey) ?: return
        mainHandler.post { runCatching { nm?.cancel(id) } }
    }

    private fun createChannels() {
        val manager = nm ?: return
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
            description = "1:1 notifications mirrored from Host phone."
        }
        manager.createNotificationChannel(otpChannel)
        manager.createNotificationChannel(normalChannel)
    }

    companion object {
        private const val OTP_CHANNEL_ID = "ghostbridge_otp_alerts"
        private const val NORMAL_CHANNEL_ID = "ghostbridge_mirrored_notifs"
    }
}
