package com.ghostbridge.app.controller

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.ghostbridge.app.MainActivity
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.CallActionType
import com.ghostbridge.app.data.model.CallStatePayload
import com.ghostbridge.app.data.model.CallStatus
import com.ghostbridge.app.ui.permissions.PermissionHelper

/**
 * Shows a high-priority heads-up popup notification on Samsung for incoming Redmi calls
 * (Accept / Reject without opening the app!), and a silent ongoing chronometer notification
 * while dialing/active (Mute / Speaker / End right from the notification shade).
 */
class CallNotifier(private val context: Context) {

    private val tag = "CallNotif"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val nm = context.getSystemService(NotificationManager::class.java)

    init {
        runCatching { createChannels() }
    }

    fun update(state: CallStatePayload) {
        mainHandler.post {
            runCatching {
                if (!PermissionHelper.hasPostNotificationsPermission(context)) return@runCatching
                val manager = nm ?: return@runCatching

                if (state.state == CallStatus.IDLE) {
                    manager.cancel(INCOMING_NOTIF_ID)
                    manager.cancel(ACTIVE_NOTIF_ID)
                    return@runCatching
                }

                val callerTitle = state.contactName.ifBlank {
                    state.number.ifBlank { "Unknown Caller" }
                }

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val openPi = PendingIntent.getActivity(
                    context,
                    INCOMING_NOTIF_ID,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                if (state.state == CallStatus.RINGING) {
                    manager.cancel(ACTIVE_NOTIF_ID)
                    val notif = NotificationCompat.Builder(context, INCOMING_CHANNEL_ID)
                        .setSmallIcon(android.R.drawable.sym_call_incoming)
                        .setColor(0xFF34D399.toInt())
                        .setContentTitle("Incoming call on Redmi")
                        .setContentText(
                            if (state.contactName.isNotBlank() && state.number.isNotBlank()) {
                                "$callerTitle • ${state.number}"
                            } else {
                                callerTitle
                            }
                        )
                        .setCategory(NotificationCompat.CATEGORY_CALL)
                        .setPriority(NotificationCompat.PRIORITY_MAX)
                        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                        .setOngoing(true)
                        .setOnlyAlertOnce(true)
                        .setContentIntent(openPi)
                        .setFullScreenIntent(openPi, true)
                        .addAction(
                            android.R.drawable.sym_call_incoming,
                            "Accept",
                            actionPendingIntent(1, CallActionType.ACCEPT)
                        )
                        .addAction(
                            android.R.drawable.ic_menu_close_clear_cancel,
                            "Decline",
                            actionPendingIntent(2, CallActionType.REJECT_OR_END)
                        )
                        .build()
                    manager.notify(INCOMING_NOTIF_ID, notif)
                } else {
                    manager.cancel(INCOMING_NOTIF_ID)
                    val label = when (state.state) {
                        CallStatus.DIALING -> "Dialing on Redmi • ${state.number}"
                        CallStatus.ACTIVE -> buildString {
                            append(state.number.ifBlank { "Active call on Redmi" })
                            if (state.isMuted) append(" • Muted")
                            if (state.isSpeakerOn) append(" • Speaker")
                        }
                        else -> ""
                    }
                    val builder = NotificationCompat.Builder(context, ACTIVE_CHANNEL_ID)
                        .setSmallIcon(android.R.drawable.stat_sys_phone_call)
                        .setColor(0xFF38BDF8.toInt())
                        .setContentTitle(callerTitle)
                        .setContentText(label)
                        .setCategory(NotificationCompat.CATEGORY_CALL)
                        .setPriority(NotificationCompat.PRIORITY_LOW)
                        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                        .setOngoing(true)
                        .setOnlyAlertOnce(true)
                        .setContentIntent(openPi)
                        .addAction(
                            android.R.drawable.ic_btn_speak_now,
                            if (state.isMuted) "Unmute" else "Mute",
                            actionPendingIntent(3, CallActionType.TOGGLE_MUTE)
                        )
                        .addAction(
                            android.R.drawable.ic_lock_silent_mode_off,
                            if (state.isSpeakerOn) "Spkr ON" else "Speaker",
                            actionPendingIntent(4, CallActionType.TOGGLE_SPEAKER)
                        )
                        .addAction(
                            android.R.drawable.ic_menu_close_clear_cancel,
                            "End",
                            actionPendingIntent(5, CallActionType.REJECT_OR_END)
                        )

                    if (state.state == CallStatus.ACTIVE && state.startedAtMs > 0L) {
                        builder.setUsesChronometer(true).setWhen(state.startedAtMs)
                    }
                    manager.notify(ACTIVE_NOTIF_ID, builder.build())
                }
            }.onFailure {
                DiagnosticLog.error(tag, "Call notification update failed", it)
            }
        }
    }

    fun cancelAll() {
        mainHandler.post {
            runCatching {
                nm?.cancel(INCOMING_NOTIF_ID)
                nm?.cancel(ACTIVE_NOTIF_ID)
            }
        }
    }

    private fun actionPendingIntent(reqCode: Int, action: CallActionType): PendingIntent {
        val intent = Intent(context, CallNotifActionReceiver::class.java).apply {
            putExtra(CallNotifActionReceiver.EXTRA_CALL_ACTION, action.name)
        }
        return PendingIntent.getBroadcast(
            context,
            INCOMING_NOTIF_ID + reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createChannels() {
        val manager = nm ?: return
        val incoming = NotificationChannel(
            INCOMING_CHANNEL_ID,
            "Incoming Redmi Calls",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Heads-up popup for incoming calls on Host phone."
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 250, 400)
        }
        val active = NotificationChannel(
            ACTIVE_CHANNEL_ID,
            "Active Redmi Calls",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Silent ongoing controls (Mute / Speaker / End) during Redmi calls."
            setShowBadge(false)
        }
        manager.createNotificationChannel(incoming)
        manager.createNotificationChannel(active)
    }

    companion object {
        private const val INCOMING_CHANNEL_ID = "ghostbridge_incoming_call"
        private const val ACTIVE_CHANNEL_ID = "ghostbridge_active_call"
        private const val INCOMING_NOTIF_ID = 5001
        private const val ACTIVE_NOTIF_ID = 5002
    }
}
