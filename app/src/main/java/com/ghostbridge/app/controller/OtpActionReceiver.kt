package com.ghostbridge.app.controller

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast

class OtpActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val otp = intent?.getStringExtra(EXTRA_OTP) ?: return
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, -1)

        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText("OTP", otp))
        Toast.makeText(context, "OTP $otp copied", Toast.LENGTH_SHORT).show()

        if (notifId != -1) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.cancel(notifId)
        }
    }

    companion object {
        const val EXTRA_OTP = "extra_otp"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
    }
}
