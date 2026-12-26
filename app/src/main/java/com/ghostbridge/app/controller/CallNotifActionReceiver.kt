package com.ghostbridge.app.controller

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ghostbridge.app.GhostBridgeApp
import com.ghostbridge.app.data.model.CallActionType

class CallNotifActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val raw = intent?.getStringExtra(EXTRA_CALL_ACTION) ?: return
        val action = runCatching { CallActionType.valueOf(raw) }.getOrNull() ?: return
        val app = context.applicationContext as? GhostBridgeApp ?: return
        app.controllerManager.sendCallAction(action)
    }

    companion object {
        const val EXTRA_CALL_ACTION = "extra_call_action"
    }
}
