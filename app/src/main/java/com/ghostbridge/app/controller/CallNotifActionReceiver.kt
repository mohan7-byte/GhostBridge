package com.ghostbridge.app.controller

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ghostbridge.app.GhostBridgeApp
import com.ghostbridge.app.data.model.CallActionType

class CallNotifActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val raw = intent?.getStringExtra(EXTRA_CALL_ACTION) ?: return
        val callerNumber = intent.getStringExtra(EXTRA_CALLER_NUMBER).orEmpty()
        val app = context.applicationContext as? GhostBridgeApp ?: return
        val ctrl = app.controllerManager

        when (raw) {
            ACT_BRIDGE_ACCEPT -> ctrl.acceptBridgedIncoming(callerNumber)
            ACT_BRIDGE_DECLINE -> ctrl.declineBridgedIncoming(callerNumber)
            ACT_ACCEPT -> ctrl.sendCallAction(CallActionType.ACCEPT)
            ACT_REJECT_OR_END -> ctrl.sendCallAction(CallActionType.REJECT_OR_END)
            ACT_TOGGLE_MUTE -> ctrl.sendCallAction(CallActionType.TOGGLE_MUTE)
            ACT_TOGGLE_SPEAKER -> ctrl.sendCallAction(CallActionType.TOGGLE_SPEAKER)
            else -> runCatching { CallActionType.valueOf(raw) }.getOrNull()?.let { ctrl.sendCallAction(it) }
        }
    }

    companion object {
        const val EXTRA_CALL_ACTION = "extra_call_action"
        const val EXTRA_CALLER_NUMBER = "extra_caller_number"
        const val ACT_ACCEPT = "ACCEPT"
        const val ACT_REJECT_OR_END = "REJECT_OR_END"
        const val ACT_TOGGLE_MUTE = "TOGGLE_MUTE"
        const val ACT_TOGGLE_SPEAKER = "TOGGLE_SPEAKER"
        const val ACT_BRIDGE_ACCEPT = "BRIDGE_ACCEPT"
        const val ACT_BRIDGE_DECLINE = "BRIDGE_DECLINE"
    }
}
