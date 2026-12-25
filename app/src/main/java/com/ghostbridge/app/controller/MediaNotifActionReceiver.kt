package com.ghostbridge.app.controller

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ghostbridge.app.GhostBridgeApp
import com.ghostbridge.app.data.model.MediaAction

class MediaNotifActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val actionStr = intent?.getStringExtra(EXTRA_MEDIA_ACTION) ?: return
        val action = runCatching { MediaAction.valueOf(actionStr) }.getOrNull() ?: return
        val app = context.applicationContext as? GhostBridgeApp ?: return
        app.controllerManager.sendMediaControl(action)
    }

    companion object {
        const val EXTRA_MEDIA_ACTION = "extra_media_action"
    }
}
