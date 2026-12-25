package com.ghostbridge.app.controller

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.ghostbridge.app.GhostBridgeApp

class MirroredNotifActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as? GhostBridgeApp ?: return
        val notifKey = intent?.getStringExtra(EXTRA_NOTIF_KEY) ?: return

        when (intent.action) {
            ACTION_DISMISS -> {
                app.controllerManager.dismissRemoteNotification(notifKey)
            }
            ACTION_TRIGGER -> {
                val actionIndex = intent.getIntExtra(EXTRA_ACTION_INDEX, -1)
                if (actionIndex < 0) return
                val replyBundle = RemoteInput.getResultsFromIntent(intent)
                val replyText = replyBundle?.getCharSequence(KEY_REPLY_TEXT)?.toString()
                app.controllerManager.triggerRemoteNotificationAction(notifKey, actionIndex, replyText)
            }
        }
    }

    companion object {
        const val ACTION_DISMISS = "com.ghostbridge.app.action.MIRROR_NOTIF_DISMISS"
        const val ACTION_TRIGGER = "com.ghostbridge.app.action.MIRROR_NOTIF_TRIGGER"
        const val EXTRA_NOTIF_KEY = "extra_notif_key"
        const val EXTRA_ACTION_INDEX = "extra_action_index"
        const val KEY_REPLY_TEXT = "ghostbridge_reply_text"
    }
}
