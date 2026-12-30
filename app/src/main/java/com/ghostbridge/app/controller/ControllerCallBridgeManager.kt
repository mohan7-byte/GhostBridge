package com.ghostbridge.app.controller

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.telecom.TelecomManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import com.ghostbridge.app.data.log.DiagnosticLog
import com.ghostbridge.app.data.model.normalizePhoneLast10
import com.ghostbridge.app.ui.permissions.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class ExpectedBridgeAction {
    AUTO_ANSWER,
    AUTO_REJECT
}

data class ExpectedBridgeCall(
    val primaryLast10: String,
    val fallbackHostLast10: String,
    val action: ExpectedBridgeAction,
    val expiresAtMs: Long
)

/**
 * Controller (Samsung) incoming call bridge expectation manager + Android 10 compatible
 * PhoneStateListener fallback (used automatically if ROLE_CALL_SCREENING isn't granted).
 */
class ControllerCallBridgeManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val tag = "CallBridgeCtrl"
    private val mainHandler = Handler(Looper.getMainLooper())
    private val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
    private val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

    @Volatile
    private var expected: ExpectedBridgeCall? = null

    private var listenerRegistered = false
    private var acceptJob: Job? = null

    @Suppress("DEPRECATION")
    private val phoneStateListener = object : PhoneStateListener() {
        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
            if (state != TelephonyManager.CALL_STATE_RINGING) return
            val act = matchAndPeek(phoneNumber.orEmpty()) ?: return
            DiagnosticLog.info(tag, "PhoneStateListener matched RINGING ($phoneNumber) -> $act")
            when (act) {
                ExpectedBridgeAction.AUTO_ANSWER -> {
                    clearExpectation()
                    triggerAutoAnswerWithRetry()
                }
                ExpectedBridgeAction.AUTO_REJECT -> {
                    clearExpectation()
                    triggerAutoReject()
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    fun ensureFallbackListener() {
        if (listenerRegistered) return
        if (!PermissionHelper.hasPhoneStatePermission(context)) return
        mainHandler.post {
            runCatching {
                telephonyManager?.listen(phoneStateListener, PhoneStateListener.LISTEN_CALL_STATE)
                listenerRegistered = true
            }.onFailure {
                DiagnosticLog.error(tag, "Failed registering fallback PhoneStateListener", it)
            }
        }
    }

    fun expectCall(
        expectedCallerNumber: String,
        hostNumberFallback: String,
        action: ExpectedBridgeAction,
        ttlMs: Long
    ) {
        val primary = normalizePhoneLast10(expectedCallerNumber)
        val fallback = normalizePhoneLast10(hostNumberFallback)
        expected = ExpectedBridgeCall(
            primaryLast10 = primary,
            fallbackHostLast10 = fallback,
            action = action,
            expiresAtMs = System.currentTimeMillis() + ttlMs
        )
        DiagnosticLog.info(tag, "Expecting $action primary=$primary fallback=$fallback for ${ttlMs}ms")
        ensureFallbackListener()
    }

    fun clearExpectation() {
        expected = null
    }

    fun matchAndPeek(incomingRaw: String): ExpectedBridgeAction? {
        val exp = expected ?: return null
        if (System.currentTimeMillis() > exp.expiresAtMs) {
            expected = null
            return null
        }
        val inc = normalizePhoneLast10(incomingRaw)
        val matched = when {
            inc.isEmpty() -> true // Some carriers hide forwarded caller ID briefly
            exp.primaryLast10.isNotEmpty() && inc == exp.primaryLast10 -> true
            exp.fallbackHostLast10.isNotEmpty() && inc == exp.fallbackHostLast10 -> true
            else -> false
        }
        return if (matched) exp.action else null
    }

    fun consumeMatch(incomingRaw: String): ExpectedBridgeAction? {
        val act = matchAndPeek(incomingRaw) ?: return null
        expected = null
        return act
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun triggerAutoAnswerWithRetry() {
        acceptJob?.cancel()
        acceptJob = scope.launch(Dispatchers.IO) {
            if (!PermissionHelper.hasAnswerCallsPermission(context) || telecomManager == null) {
                DiagnosticLog.error(tag, "Missing ANSWER_PHONE_CALLS permission for auto-answer")
                return@launch
            }
            val delays = listOf(220L, 320L, 450L, 600L, 750L)
            for (d in delays) {
                delay(d)
                val state = runCatching { telephonyManager?.callState }.getOrNull()
                if (state == TelephonyManager.CALL_STATE_OFFHOOK) {
                    DiagnosticLog.info(tag, "Bridged call answered (OFFHOOK)")
                    return@launch
                }
                if (state == TelephonyManager.CALL_STATE_IDLE) {
                    continue
                }
                val ok = runCatching {
                    telecomManager.acceptRingingCall()
                    true
                }.getOrDefault(false)
                if (ok) {
                    DiagnosticLog.info(tag, "acceptRingingCall() invoked")
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun triggerAutoReject() {
        scope.launch(Dispatchers.IO) {
            if (!PermissionHelper.hasAnswerCallsPermission(context) || telecomManager == null) return@launch
            delay(150L)
            runCatching { telecomManager.endCall() }
            DiagnosticLog.info(tag, "endCall() invoked for AUTO_REJECT")
        }
    }

    companion object {
        @Volatile
        var activeInstance: ControllerCallBridgeManager? = null
    }
}
