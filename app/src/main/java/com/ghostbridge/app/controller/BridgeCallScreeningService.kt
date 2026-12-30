package com.ghostbridge.app.controller

import android.telecom.Call
import android.telecom.CallScreeningService
import com.ghostbridge.app.data.log.DiagnosticLog

/**
 * Silent Samsung CallScreeningService (requires ROLE_CALL_SCREENING — does NOT replace
 * Samsung's default Phone/Dialer app!). Intercepts only expected Remote Call Bridge calls:
 * - AUTO_ANSWER: silences Samsung ringer and auto-answers immediately.
 * - AUTO_REJECT: silently rejects Busy-Forwarded call when user tapped Decline on Samsung.
 */
class BridgeCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        val rawNumber = runCatching { callDetails.handle?.schemeSpecificPart.orEmpty() }.getOrDefault("")
        val mgr = ControllerCallBridgeManager.activeInstance
        val action = mgr?.consumeMatch(rawNumber)

        if (action == null) {
            respondToCall(
                callDetails,
                CallResponse.Builder()
                    .setDisallowCall(false)
                    .setRejectCall(false)
                    .setSilenceCall(false)
                    .build()
            )
            return
        }

        DiagnosticLog.info("CallScreen", "Intercepted bridge call ($rawNumber) -> $action")
        when (action) {
            ExpectedBridgeAction.AUTO_REJECT -> {
                respondToCall(
                    callDetails,
                    CallResponse.Builder()
                        .setDisallowCall(true)
                        .setRejectCall(true)
                        .setSkipCallLog(false)
                        .setSkipNotification(true)
                        .build()
                )
            }

            ExpectedBridgeAction.AUTO_ANSWER -> {
                respondToCall(
                    callDetails,
                    CallResponse.Builder()
                        .setSilenceCall(true)
                        .setDisallowCall(false)
                        .build()
                )
                mgr.triggerAutoAnswerWithRetry()
            }
        }
    }
}
