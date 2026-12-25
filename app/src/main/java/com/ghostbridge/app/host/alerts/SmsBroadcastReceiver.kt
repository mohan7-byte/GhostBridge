package com.ghostbridge.app.host.alerts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.AlertEventPayload
import com.ghostbridge.app.data.model.AlertSourceType
import java.util.UUID

class SmsBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = runCatching {
            Telephony.Sms.Intents.getMessagesFromIntent(intent)
        }.getOrNull() ?: return
        if (messages.isEmpty()) return

        val grouped = LinkedHashMap<String, StringBuilder>()
        var timestamp = System.currentTimeMillis()
        for (sms in messages) {
            val sender = sms.displayOriginatingAddress ?: sms.originatingAddress ?: "SMS"
            val body = sms.displayMessageBody ?: sms.messageBody ?: ""
            timestamp = sms.timestampMillis.takeIf { it > 0L } ?: timestamp
            grouped.getOrPut(sender) { StringBuilder() }.append(body)
        }

        for ((sender, bodyBuilder) in grouped) {
            val body = bodyBuilder.toString().trim()
            if (body.isEmpty()) continue
            val otp = OtpExtractor.extract(body)
            DiagnosticLog.info("SMS", "From $sender (${body.length} chars, otp=${otp != null})")
            HostAlertBus.emit(
                AlertEventPayload(
                    id = UUID.randomUUID().toString(),
                    sourceType = AlertSourceType.SMS,
                    appName = "SMS",
                    packageName = "sms",
                    sender = sender,
                    title = sender,
                    body = body,
                    otpCode = otp,
                    timestampMs = timestamp
                )
            )
        }
    }
}
